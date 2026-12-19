use std::collections::HashSet;
use std::io::Read;
use std::sync::Arc;
use std::thread;
use std::time::{Duration, Instant};

use reqwest::blocking::Client;
use serde_json::Value;
use url::Url;

use crate::{
    CoreError,
    diagnostics::Diagnostics,
    http_capture::{self, CaptureMode, HttpRecorder},
    operation::RequestControl,
};

use super::{Card, SearchRequest, filter, parse};

const BASE: &str = "https://www.ladies.de";
const MAX_RESPONSE_BYTES: u64 = 8 * 1024 * 1024;
// An untrusted page count must not authorize unbounded requests; normal runs use the source total.
const MAX_PAGINATION_PAGES: u32 = 1024;

pub(super) struct Response {
    pub(super) status: u16,
    pub(super) body: String,
    pub(super) same_path: bool,
}

pub(super) trait Transport {
    fn get(&self, url: &str) -> Result<Response, CoreError>;
    fn get_cancellable(
        &self,
        url: &str,
        control: Option<&RequestControl>,
    ) -> Result<Response, CoreError> {
        if let Some(control) = control {
            control.check()?;
        }
        let response = self.get(url)?;
        if let Some(control) = control {
            control.check()?;
        }
        Ok(response)
    }
    fn diagnostics(&self) -> Option<&Diagnostics> {
        None
    }
    fn log_event(&self, component: &str, message: impl AsRef<str>) {
        if let Some(log) = self.diagnostics() {
            if component == "PARSER" {
                log.debug(component, message);
            } else {
                log.event(component, message);
            }
        }
    }
    fn log_html(&self, stage: &str, html: &str) {
        if let Some(log) = self.diagnostics() {
            log.html(stage, html);
        }
    }
    fn wait_between_pages(&self) {}
}

pub(super) struct SourceHttp {
    client: Client,
    diagnostics: Arc<Diagnostics>,
    recorder: Arc<HttpRecorder>,
}

impl SourceHttp {
    pub(super) fn new(
        diagnostics: Arc<Diagnostics>,
        recorder: Arc<HttpRecorder>,
    ) -> Result<Self, CoreError> {
        let client = Client::builder()
            .cookie_store(true)
            // Redirects are followed explicitly so each actual network response can be captured.
            .redirect(reqwest::redirect::Policy::none())
            .timeout(Duration::from_secs(25))
            .user_agent(
                "Mozilla/5.0 (Macintosh; Intel Mac OS X 10_15_7) \
                 AppleWebKit/537.36 (KHTML, like Gecko) Chrome/141.0 Safari/537.36",
            )
            .build()
            .map_err(|e| CoreError::Source(format!("HTTP initialization failed: {e}")))?;
        Ok(Self {
            client,
            diagnostics,
            recorder,
        })
    }

    pub(super) fn get_profile(
        &self,
        url: &str,
        advert_id: &str,
        control: Option<&RequestControl>,
    ) -> Result<ProfileObservation, CoreError> {
        let url = parse::valid_profile_url(url)
            .ok_or_else(|| CoreError::InvalidInput("Invalid Ladies profile URL".into()))?;
        let response = self.get_cancellable(&url, control)?;
        match classify_profile_status(&response, advert_id) {
            Ok(("ACTIVE", _)) => Ok(ProfileObservation::Active(response.body)),
            Ok((_, code)) => Ok(ProfileObservation::Unavailable(code)),
            Err(_)
                if response.status == 200
                    && response.same_path
                    && parse::profile_without_explicit_id(&response.body) =>
            {
                Ok(ProfileObservation::Unverified(response.body))
            }
            Err(error) => Err(error),
        }
    }
}

pub(super) enum ProfileObservation {
    Active(String),
    // Keep existing metadata parsing without asserting an unproven status.
    Unverified(String),
    Unavailable(u16),
}

fn classify_profile_status(
    response: &Response,
    advert_id: &str,
) -> Result<(&'static str, u16), CoreError> {
    match response.status {
        404 | 410 if response.same_path && !parse::verification_page(&response.body) => {
            Ok(("UNAVAILABLE", response.status))
        }
        200 if response.same_path && parse::confirms_profile(&response.body, advert_id) => {
            Ok(("ACTIVE", 200))
        }
        _ => Err(CoreError::Source(format!(
            "Profile status could not be verified (HTTP {})",
            response.status
        ))),
    }
}

fn check_redirect(
    log: &Diagnostics,
    requested_path: &str,
    response_path: &str,
    status: u16,
    body: &str,
) -> Result<(), CoreError> {
    if status == 200 && response_path != requested_path {
        log.html("unexpected_redirect", body);
        return Err(CoreError::Source(format!(
            "Die Website hat statt der angeforderten Seite {} die Seite {} geliefert.",
            requested_path, response_path
        )));
    }
    Ok(())
}

fn redirect_target(
    current: &Url,
    status: u16,
    location: Option<&str>,
    followed: usize,
) -> Result<Option<Url>, CoreError> {
    if !matches!(status, 301 | 302 | 303 | 307 | 308) {
        return Ok(None);
    }
    let Some(location) = location else {
        return Ok(None);
    };
    if followed >= 5 {
        return Err(CoreError::Source("Too many source redirects".into()));
    }
    let target = current
        .join(location)
        .map_err(|error| CoreError::Source(format!("Invalid redirect URL: {error}")))?;
    if target.scheme() != "https"
        || !matches!(target.host_str(), Some("www.ladies.de" | "ladies.de"))
    {
        return Err(CoreError::Source(
            "Source redirected outside ladies.de".into(),
        ));
    }
    Ok(Some(target))
}

impl Transport for SourceHttp {
    fn diagnostics(&self) -> Option<&Diagnostics> {
        Some(self.diagnostics.as_ref())
    }

    fn get(&self, url: &str) -> Result<Response, CoreError> {
        let parsed =
            Url::parse(url).map_err(|_| CoreError::InvalidInput("Malformed source URL".into()))?;
        if parsed.scheme() != "https" || parsed.host_str() != Some("www.ladies.de") {
            return Err(CoreError::InvalidInput(
                "HTTP is restricted to www.ladies.de".into(),
            ));
        }
        let accept = if parsed.path().starts_with("/api/") {
            "application/json, */*"
        } else {
            "text/html, application/xhtml+xml, */*"
        };
        let requested_path = parsed.path().to_owned();
        let request_started = Instant::now();
        let mut current_url = parsed;
        let mut followed = 0usize;
        let (mut response, mut observation, started, capture_epoch) = loop {
            let started = Instant::now();
            let remaining = Duration::from_secs(25).saturating_sub(request_started.elapsed());
            if remaining.is_zero() {
                return Err(CoreError::Source("Source HTTP request timed out".into()));
            }
            let request = self
                .client
                .get(current_url.clone())
                .timeout(remaining)
                .header("Accept", accept)
                .header("Accept-Language", "de-DE,de;q=0.9,en;q=0.7")
                .header("Referer", BASE)
                .header("DNT", "1")
                .build()
                .map_err(|error| {
                    CoreError::Source(format!("Source HTTP request failed: {error}"))
                })?;
            let (mut observation, capture_epoch) = self.recorder.begin_request(&request, false);
            let sent = self.client.execute(request);
            let response = match sent {
                Ok(response) => response,
                Err(error) => {
                    self.recorder
                        .record_send_failure(observation, capture_epoch, started, &error);
                    self.diagnostics
                        .error("HTTP", format!("GET failure {url}: {error}"));
                    return Err(CoreError::Source(format!(
                        "Source HTTP request failed: {error}"
                    )));
                }
            };
            let status = response.status().as_u16();
            if matches!(status, 301 | 302 | 303 | 307 | 308) {
                let location = response
                    .headers()
                    .get(reqwest::header::LOCATION)
                    .and_then(|header| header.to_str().ok());
                let next = redirect_target(response.url(), status, location, followed);
                if next.as_ref().is_err() || matches!(next, Ok(Some(_))) {
                    if let Some(mut obs) = observation.take() {
                        obs.receive_headers(&response, started.elapsed(), None);
                        obs.body_omitted = Some("redirect_body_not_read".into());
                        self.recorder.record_for_epoch(obs, capture_epoch);
                    }
                }
                if let Some(target) = next? {
                    current_url = target;
                    followed += 1;
                    continue;
                }
                // A 3xx without Location is a terminal response and body is processed below.
            }
            break (response, observation, started, capture_epoch);
        };
        let header_duration = started.elapsed();
        let status = response.status().as_u16();
        let response_type = response
            .headers()
            .get(reqwest::header::CONTENT_TYPE)
            .and_then(|value| value.to_str().ok())
            .unwrap_or("not specified")
            .to_owned();
        if let Some(obs) = observation.as_mut() {
            obs.receive_headers(&response, header_duration, Some("not specified"));
            obs.final_url = response.url().to_string();
        }
        self.diagnostics.debug(
            "HTTP",
            format!(
                "Response status={status} type={response_type} final_url={} content_length={:?}",
                response.url(),
                response.content_length()
            ),
        );
        self.diagnostics
            .phase("HTTP", "request_until_headers", started);
        let redirected_path = response.url().path().to_owned();
        let body_started = Instant::now();
        let mut bytes = Vec::new();
        let read_result = response
            .by_ref()
            .take(MAX_RESPONSE_BYTES + 1)
            .read_to_end(&mut bytes);
        if let Some(obs) = observation.as_mut() {
            obs.body_elapsed_ms = body_started.elapsed().as_millis() as u64;
            obs.response_size = Some(bytes.len() as u64);
        }
        self.diagnostics
            .phase("HTTP", "response_body_read", body_started);
        if let Err(error) = read_result {
            if let Some(mut obs) = observation.take() {
                obs.error = Some(error.to_string());
                obs.body_omitted = Some("read_failed".into());
                self.recorder.record_for_epoch(obs, capture_epoch);
            }
            return Err(CoreError::Source(format!(
                "Source HTTP read failed: {error}"
            )));
        }
        if bytes.len() as u64 > MAX_RESPONSE_BYTES {
            if let Some(mut obs) = observation.take() {
                obs.error = Some("Source response size limit exceeded".into());
                obs.body_omitted = Some("source_limit".into());
                self.recorder.record_for_epoch(obs, capture_epoch);
            }
            return Err(CoreError::Source(
                "Source response size limit exceeded".into(),
            ));
        }
        let body = match String::from_utf8(bytes) {
            Ok(body) => body,
            Err(_) => {
                if let Some(mut obs) = observation.take() {
                    obs.error = Some("Source response is not UTF-8".into());
                    obs.body_omitted = Some("invalid_utf8".into());
                    self.recorder.record_for_epoch(obs, capture_epoch);
                }
                return Err(CoreError::Source("Source response is not UTF-8".into()));
            }
        };
        if let Some(mut obs) = observation {
            obs.response_size = Some(body.len() as u64);
            if self.recorder.mode() == CaptureMode::Text
                && body.len() <= http_capture::MAX_BODY_BYTES
            {
                obs.body = Some(body.clone());
            } else if body.len() > http_capture::MAX_BODY_BYTES {
                obs.body_omitted = Some("body_over_2_mib".into());
            }
            self.recorder.record_for_epoch(obs, capture_epoch);
        }
        self.diagnostics.debug(
            "HTTP",
            format!("Response bytes={} status={status}", body.len()),
        );
        check_redirect(
            &self.diagnostics,
            &requested_path,
            &redirected_path,
            status,
            &body,
        )?;
        if status >= 400 {
            self.diagnostics.html("http_error", &body);
        }
        Ok(Response {
            status,
            body,
            same_path: requested_path == redirected_path,
        })
    }

    fn wait_between_pages(&self) {
        thread::sleep(Duration::from_millis(350));
    }
}

pub(super) struct DownloadedSearch {
    pub cards: Vec<Card>,
    pub city: String,
    pub city_slug: String,
    pub server_count: Option<u32>,
    pub total_pages: u32,
    pub fetched_pages: u32,
    pub partial: bool,
    pub radius_boundary_stopped: bool,
    pub radius_verified: bool,
}

#[derive(Clone)]
pub(super) struct PaginationState {
    city_slug: String,
    radius_km: u32,
    filter_path: String,
    known_total: Option<u32>,
    pub(super) total_pages: u32,
    pub(super) fetched_pages: u32,
    pub(super) server_count: Option<u32>,
    next_page: u32,
    target: u32,
    pub(super) partial: bool,
    pub(super) radius_verified: bool,
    pub(super) boundary_stopped: bool,
    parsed_cards: usize,
    seen: HashSet<String>,
}

impl PaginationState {
    fn finalize(&mut self) {
        if !self.boundary_stopped && (self.next_page <= self.target || self.known_total.is_none()) {
            self.partial = true;
        }
        let count_mismatch = self
            .server_count
            .is_some_and(|count| self.seen.len() as u32 != count);
        if count_mismatch || (self.boundary_stopped && self.server_count.is_none()) {
            self.partial = true;
        }
    }

    pub(super) fn unique_card_count(&self) -> usize {
        self.seen.len()
    }

    pub(super) fn parsed_card_count(&self) -> usize {
        self.parsed_cards
    }
}

pub(super) struct FirstPageResult {
    pub cards: Vec<Card>,
    pub city: String,
    pub city_slug: String,
    pub server_count: Option<u32>,
    pub total_pages: u32,
    pub fetched_pages: u32,
    pub partial: bool,
    pub radius_boundary_stopped: bool,
    pub radius_verified: bool,
    pub has_more: bool,
    pub pagination: Option<PaginationState>,
}

pub(super) struct NextPageOutcome {
    pub new_cards: Vec<Card>,
    pub current_page: u32,
    pub server_count: Option<u32>,
    pub total_pages: u32,
    pub fetched_pages: u32,
    pub partial: bool,
    pub radius_boundary_stopped: bool,
    pub radius_verified: bool,
    pub has_more: bool,
}

fn can_fetch_next(page: u32, target: u32, server_count: Option<u32>) -> bool {
    page <= target
        && page <= MAX_PAGINATION_PAGES
        && server_count.is_none_or(|count| page <= count.saturating_add(1))
}

fn resolve_location<T: Transport>(
    client: &T,
    city: &str,
    control: Option<&RequestControl>,
) -> (String, String) {
    let fallback = (filter::slugify_city(city), city.trim().to_owned());
    let mut url = Url::parse(&format!("{BASE}/api/location")).expect("constant source URL");
    url.query_pairs_mut()
        .append_pair("searchString", city)
        .append_pair("searchAddAlleRegionen", "false");
    let Ok(response) = client.get_cancellable(url.as_str(), control) else {
        return fallback;
    };
    if response.status != 200 {
        return fallback;
    }
    let Ok(payload) = serde_json::from_str::<Value>(&response.body) else {
        return fallback;
    };
    let mut best: Option<(i32, String, String)> = None;
    fn inspect(node: &Value, wanted: &str, best: &mut Option<(i32, String, String)>) {
        if let Value::Object(map) = node {
            let get = |keys: &[&str]| -> Option<String> {
                keys.iter()
                    .find_map(|wanted| {
                        map.iter()
                            .find(|(key, _)| key.eq_ignore_ascii_case(wanted))
                            .and_then(|(_, value)| value.as_str())
                    })
                    .map(str::trim)
                    .filter(|s| !s.is_empty())
                    .map(str::to_owned)
            };
            if let (Some(slug), Some(name)) = (
                get(&["slug", "seoSlug", "urlSlug"]),
                get(&["name", "title", "ort", "locationName"]),
            ) {
                let candidate = name.to_lowercase();
                let score = if candidate == wanted {
                    100
                } else if candidate.starts_with(wanted) {
                    70
                } else if candidate.contains(wanted) {
                    40
                } else {
                    0
                };
                if score > 0
                    && slug
                        .chars()
                        .all(|c| c.is_ascii_lowercase() || c.is_ascii_digit() || c == '-')
                    && best.as_ref().is_none_or(|(value, _, _)| score > *value)
                {
                    *best = Some((score, slug, name));
                }
            }
            for value in map.values() {
                inspect(value, wanted, best);
            }
        } else if let Value::Array(items) = node {
            for value in items {
                inspect(value, wanted, best);
            }
        }
    }
    inspect(&payload, &city.trim().to_lowercase(), &mut best);
    best.map(|(_, slug, name)| (slug, name)).unwrap_or(fallback)
}

pub(super) fn search_url(
    city_slug: &str,
    radius: u32,
    page: u32,
    filter_path: &str,
    api: bool,
) -> String {
    let api_segment = if api { "/api" } else { "" };
    let filter_segment = if filter_path.is_empty() {
        String::new()
    } else {
        format!("/{filter_path}")
    };
    format!(
        "{BASE}{api_segment}/{city_slug}/sex-anzeigen{filter_segment}?umkreis={radius}&page={page}"
    )
}

fn parse_api(response: Response, logger: Option<&Diagnostics>) -> Result<Option<Value>, CoreError> {
    if response.status == 404 {
        return Ok(None);
    }
    if response.status != 200 {
        return Err(CoreError::Source(format!(
            "Search API HTTP status {}",
            response.status
        )));
    }
    let parse_started = Instant::now();
    let payload: Value = serde_json::from_str(&response.body).map_err(|e| {
        if let Some(log) = logger {
            log.html("invalid_api_json", &response.body);
        }
        CoreError::Source(format!("Invalid source search API payload: {e}"))
    })?;
    if let Some(log) = logger {
        log.phase("PARSER", "json_parse", parse_started);
    }
    if !payload.is_object() {
        if let Some(log) = logger {
            log.html("invalid_api_shape", &response.body);
        }
        return Err(CoreError::Source(
            "Search API response is not an object".into(),
        ));
    }
    Ok(Some(payload))
}

fn number(value: Option<&Value>) -> Option<u32> {
    value.and_then(|v| {
        v.as_u64()
            .and_then(|n| u32::try_from(n).ok())
            .or_else(|| v.as_str().and_then(|s| s.parse().ok()))
    })
}

fn distance_matches(payload: &Value, requested_radius: u32) -> bool {
    match payload.get("distanceSearched") {
        None => true,
        Some(value) => number(Some(value)) == Some(requested_radius),
    }
}

#[derive(PartialEq, Eq)]
enum AppendPageOutcome {
    Cards,
    RadiusTransition,
}

fn append_page(
    profiles: &mut Vec<Card>,
    payload: &Value,
    requested_radius: u32,
    page: u32,
    logger: Option<&Diagnostics>,
) -> Result<AppendPageOutcome, CoreError> {
    let content = payload
        .get("content")
        .and_then(Value::as_str)
        .ok_or_else(|| CoreError::Source("Search API page missing HTML content".into()))?;
    let parsed = parse::parse_cards(content);
    if let Some(log) = logger {
        log.event(
            "PARSER",
            format!(
                "API page={page} cards={} {}",
                parsed.len(),
                parse::search_page_diagnostics(content)
            ),
        );
    }
    if parsed.is_empty() && !content.trim().is_empty() {
        if parse::is_radius_transition_placeholder(content, requested_radius) {
            return Ok(AppendPageOutcome::RadiusTransition);
        }
        if let Some(log) = logger {
            log.html("api_page_unrecognized_cards", content);
        }
        return Err(CoreError::Source(format!(
            "Die Folgeseite enthält keine erkennbaren Anzeigenkarten. {}",
            parse::search_page_diagnostics(content)
        )));
    }
    profiles.extend(parsed);
    Ok(AppendPageOutcome::Cards)
}

pub(super) fn fetch_search(
    client: &SourceHttp,
    request: &SearchRequest,
    control: Option<&RequestControl>,
) -> Result<DownloadedSearch, CoreError> {
    fetch_search_controlled(client, request, control)
}

#[cfg(test)]
fn fetch_search_using<T: Transport>(
    client: &T,
    request: &SearchRequest,
) -> Result<DownloadedSearch, CoreError> {
    fetch_search_controlled(client, request, None)
}

fn fetch_search_controlled<T: Transport>(
    client: &T,
    request: &SearchRequest,
    control: Option<&RequestControl>,
) -> Result<DownloadedSearch, CoreError> {
    fetch_search_mode(client, request, control, false)
}

fn check_control(control: Option<&RequestControl>) -> Result<(), CoreError> {
    if let Some(control) = control {
        control.check()?;
    }
    Ok(())
}

pub(super) fn fetch_first_page_with<T: Transport>(
    client: &T,
    request: &SearchRequest,
    control: Option<&RequestControl>,
    preview_only: bool,
) -> Result<FirstPageResult, CoreError> {
    check_control(control)?;
    filter::validate_request(request)?;
    let filter_path = filter::filter_path(request)?;
    let (city_slug, city) = resolve_location(client, &request.city, control);
    check_control(control)?;
    client.log_event(
        "SEARCH",
        format!(
            "Resolved location={} slug={} radius={} preview={} filter_path={}",
            city, city_slug, request.radius_km, preview_only, filter_path
        ),
    );
    let first = client.get_cancellable(
        &search_url(&city_slug, request.radius_km, 1, &filter_path, false),
        control,
    )?;
    if first.status == 404 {
        return Ok(FirstPageResult {
            cards: Vec::new(),
            city,
            city_slug,
            server_count: Some(0),
            total_pages: 0,
            fetched_pages: 1,
            partial: false,
            radius_boundary_stopped: false,
            radius_verified: false,
            has_more: false,
            pagination: None,
        });
    }
    if first.status != 200 {
        return Err(CoreError::Source(format!(
            "Search HTTP status {}",
            first.status
        )));
    }

    let first_parse_started = Instant::now();
    let mut total_from_html = parse::parse_config(&first.body, "totalPages");
    let mut server_count = parse::parse_config(&first.body, "advertCount");
    let mut observed_radius = parse::parse_config(&first.body, "distanceSearched");
    if observed_radius.is_some_and(|radius| radius != request.radius_km) {
        return Err(CoreError::Source(format!(
            "Search radius was expanded by the source: requested {} km, returned {} km",
            request.radius_km,
            observed_radius.unwrap_or_default()
        )));
    }
    let mut cards = parse::parse_cards(&first.body);
    if let Some(log) = client.diagnostics() {
        log.phase("PARSER", "first_html_cards", first_parse_started);
    }
    client.log_event(
        "PARSER",
        format!(
            "Search page=1 status={} cards={} pages={:?} advert_count={:?} observed_radius={:?} {}",
            first.status,
            cards.len(),
            total_from_html,
            server_count,
            observed_radius,
            parse::search_page_diagnostics(&first.body)
        ),
    );
    if cards.is_empty()
        && (server_count != Some(0) || total_from_html.is_some_and(|pages| pages > 1))
    {
        // Before declaring parser drift, try the API's first-page card representation.
        let diagnostic = parse::search_page_diagnostics(&first.body);
        client.log_html("search_page_1_unrecognized", &first.body);
        client.log_event("SEARCH", "Attempting JSON API fallback for page 1");
        let first_api = client
            .get_cancellable(
                &search_url(&city_slug, request.radius_km, 1, &filter_path, true),
                control,
            )
            .and_then(|response| parse_api(response, client.diagnostics()))
            .map_err(|err| {
                CoreError::Source(format!(
                    "Such-HTML unlesbar ({diagnostic}); API-Fallback fehlgeschlagen: {err}"
                ))
            })?
            .ok_or_else(|| {
                CoreError::Source(format!(
                    "Such-HTML unlesbar ({diagnostic}); API-Seite 1 wurde nicht gefunden"
                ))
            })?;
        if first_api
            .pointer("/pagination/currentPage")
            .is_some_and(|value| number(Some(value)) != Some(1))
        {
            return Err(CoreError::Source(
                "API-Fallback lieferte nicht Seite 1".into(),
            ));
        }
        let api_radius = number(first_api.get("distanceSearched"));
        if api_radius != Some(request.radius_km) {
            return Err(CoreError::Source(format!(
                "Such-HTML unlesbar ({diagnostic}); API-Radius nicht bestätigt"
            )));
        }
        let api_html = first_api
            .get("content")
            .and_then(Value::as_str)
            .ok_or_else(|| {
                CoreError::Source(format!(
                    "Such-HTML unlesbar ({diagnostic}); API enthält kein Karten-HTML"
                ))
            })?;
        let recovered = parse::parse_cards(api_html);
        if recovered.is_empty() {
            client.log_html("api_page_1_unrecognized_cards", api_html);
            return Err(CoreError::Source(format!(
                "Keine erkennbaren Anzeigenkarten in HTML oder API. HTML: {diagnostic}; API: {}",
                parse::search_page_diagnostics(api_html)
            )));
        }
        cards = recovered;
        total_from_html = number(first_api.pointer("/pagination/totalPages"));
        server_count = number(first_api.get("advertCount"));
        observed_radius = api_radius;
    }
    let radius_verified = observed_radius == Some(request.radius_km);
    let mut partial = !radius_verified;
    if cards.is_empty() {
        return Ok(FirstPageResult {
            cards,
            city,
            city_slug,
            server_count,
            total_pages: 0,
            fetched_pages: 1,
            partial,
            radius_boundary_stopped: false,
            radius_verified,
            has_more: false,
            pagination: None,
        });
    }

    let parsed_cards = cards.len();
    let mut seen = HashSet::with_capacity(parsed_cards);
    // Deduplicate page 1 immediately so persisted positions stay stable across later pages.
    cards.retain(|card| seen.insert(card.advert_id.clone()));

    let known_total = total_from_html.filter(|&total| total > 0);
    if total_from_html == Some(0) {
        partial = true;
    }
    let total_pages = known_total.unwrap_or(1);
    // Without a first-page total, one API probe can establish it; never chase an unknown end.
    let target = known_total.unwrap_or(2);
    let mut pagination = PaginationState {
        city_slug: city_slug.clone(),
        radius_km: request.radius_km,
        filter_path,
        known_total,
        total_pages,
        fetched_pages: 1,
        server_count,
        next_page: 2,
        target,
        partial,
        radius_verified,
        boundary_stopped: false,
        parsed_cards,
        seen,
    };
    let has_more = if preview_only {
        pagination.partial |= known_total != Some(1);
        pagination.partial |=
            server_count.is_some_and(|count| pagination.seen.len() as u32 != count);
        false
    } else if can_fetch_next(
        pagination.next_page,
        pagination.target,
        pagination.server_count,
    ) {
        true
    } else {
        pagination.finalize();
        false
    };
    check_control(control)?;
    Ok(FirstPageResult {
        cards,
        city,
        city_slug,
        server_count: pagination.server_count,
        total_pages: pagination.total_pages,
        fetched_pages: pagination.fetched_pages,
        partial: pagination.partial,
        radius_boundary_stopped: pagination.boundary_stopped,
        radius_verified: pagination.radius_verified,
        has_more,
        pagination: has_more.then_some(pagination),
    })
}

pub(super) fn fetch_next_page_with<T: Transport>(
    client: &T,
    state: &mut PaginationState,
    control: Option<&RequestControl>,
) -> Result<NextPageOutcome, CoreError> {
    check_control(control)?;
    client.wait_between_pages();
    check_control(control)?;
    let page = state.next_page;
    let response = parse_api(
        client.get_cancellable(
            &search_url(
                &state.city_slug,
                state.radius_km,
                page,
                &state.filter_path,
                true,
            ),
            control,
        )?,
        client.diagnostics(),
    )?;
    let Some(payload) = response else {
        state.partial = true;
        state.finalize();
        check_control(control)?;
        return Ok(NextPageOutcome {
            new_cards: Vec::new(),
            current_page: state.fetched_pages,
            server_count: state.server_count,
            total_pages: state.total_pages,
            fetched_pages: state.fetched_pages,
            partial: state.partial,
            radius_boundary_stopped: state.boundary_stopped,
            radius_verified: state.radius_verified,
            has_more: false,
        });
    };
    state.fetched_pages += 1;
    state.total_pages = state.total_pages.max(page);
    let mut stop = false;
    match payload.get("distanceSearched") {
        None => {
            state.radius_verified = false;
            state.partial = true;
        }
        Some(_) if !distance_matches(&payload, state.radius_km) => {
            state.radius_verified = false;
            state.partial = true;
            state.boundary_stopped = true;
            stop = true;
        }
        _ => {}
    }
    if !stop
        && let Some(current) = payload.pointer("/pagination/currentPage")
        && number(Some(current)) != Some(page)
    {
        state.partial = true;
        client.log_event("SEARCH", format!("Unexpected currentPage at page={page}"));
        stop = true;
    }
    let mut new_cards = Vec::new();
    if !stop {
        if let Some(value) = payload.get("advertCount") {
            match number(Some(value)) {
                Some(count) if state.server_count.is_none() => state.server_count = Some(count),
                Some(count) if state.server_count == Some(count) => {}
                _ => state.partial = true,
            }
        }
        if let Some(value) = payload.pointer("/pagination/totalPages") {
            match number(Some(value)).filter(|&total| total >= page) {
                Some(total) if state.known_total.is_none() => {
                    state.known_total = Some(total);
                    state.total_pages = total;
                    state.target = total;
                }
                Some(total) if state.known_total == Some(total) => {}
                Some(total) => {
                    state.partial = true;
                    state.target = state.target.min(total);
                }
                None => state.partial = true,
            }
        }
        let mut parsed_page = Vec::new();
        if append_page(
            &mut parsed_page,
            &payload,
            state.radius_km,
            page,
            client.diagnostics(),
        )? == AppendPageOutcome::RadiusTransition
        {
            state.boundary_stopped = true;
            client.log_event(
                "SEARCH",
                format!("Stopped at page={page} radius transition placeholder"),
            );
            stop = true;
        } else {
            state.parsed_cards += parsed_page.len();
            for card in parsed_page {
                if state.seen.insert(card.advert_id.clone()) {
                    new_cards.push(card);
                }
            }
            if new_cards.is_empty() {
                state.partial = true;
                client.log_event("SEARCH", format!("No new listing IDs at page={page}"));
                stop = true;
            } else if state.known_total.is_none() {
                state.partial = true;
                stop = true;
            } else {
                state.next_page += 1;
            }
        }
    }
    let has_more = !stop && can_fetch_next(state.next_page, state.target, state.server_count);
    if !has_more {
        state.finalize();
    }
    check_control(control)?;
    Ok(NextPageOutcome {
        new_cards,
        current_page: state.fetched_pages,
        server_count: state.server_count,
        total_pages: state.total_pages,
        fetched_pages: state.fetched_pages,
        partial: state.partial,
        radius_boundary_stopped: state.boundary_stopped,
        radius_verified: state.radius_verified,
        has_more,
    })
}

fn fetch_search_mode<T: Transport>(
    client: &T,
    request: &SearchRequest,
    control: Option<&RequestControl>,
    preview_only: bool,
) -> Result<DownloadedSearch, CoreError> {
    let first = fetch_first_page_with(client, request, control, preview_only)?;
    let mut cards = first.cards;
    let mut server_count = first.server_count;
    let mut total_pages = first.total_pages;
    let mut fetched_pages = first.fetched_pages;
    let mut partial = first.partial;
    let mut boundary_stopped = first.radius_boundary_stopped;
    let mut radius_verified = first.radius_verified;
    let mut parsed_cards = cards.len();
    if let Some(mut pagination) = first.pagination {
        let mut has_more = first.has_more;
        while has_more {
            let outcome = fetch_next_page_with(client, &mut pagination, control)?;
            cards.extend(outcome.new_cards);
            server_count = outcome.server_count;
            total_pages = outcome.total_pages;
            fetched_pages = outcome.fetched_pages;
            partial = outcome.partial;
            boundary_stopped = outcome.radius_boundary_stopped;
            radius_verified = outcome.radius_verified;
            has_more = outcome.has_more;
        }
        parsed_cards = pagination.parsed_card_count();
        debug_assert_eq!(cards.len(), pagination.unique_card_count());
    }
    let count_mismatch = server_count.is_some_and(|count| cards.len() as u32 != count);
    client.log_event(
        "SEARCH",
        format!(
            "Search completed cards={} parsed_cards={} duplicates={} server_count={:?} count_mismatch={} fetched_pages={} total_pages={} partial={} radius_verified={} boundary_stopped={}",
            cards.len(),
            parsed_cards,
            parsed_cards.saturating_sub(cards.len()),
            server_count,
            count_mismatch,
            fetched_pages,
            total_pages,
            partial,
            radius_verified,
            boundary_stopped
        ),
    );
    check_control(control)?;
    Ok(DownloadedSearch {
        cards,
        city: first.city,
        city_slug: first.city_slug,
        server_count,
        total_pages,
        fetched_pages,
        partial,
        radius_boundary_stopped: boundary_stopped,
        radius_verified,
    })
}

#[cfg(test)]
mod tests {
    use super::*;
    use serde_json::json;
    use std::collections::HashMap;

    #[derive(Default)]
    struct Mock {
        pages: HashMap<String, (u16, String)>,
    }

    impl Mock {
        fn with(mut self, url: &str, status: u16, body: &str) -> Self {
            self.pages.insert(url.to_owned(), (status, body.to_owned()));
            self
        }
    }

    impl Transport for Mock {
        fn get(&self, url: &str) -> Result<Response, CoreError> {
            let (status, body) = self
                .pages
                .get(url)
                .unwrap_or_else(|| panic!("Unexpected {url}"));
            Ok(Response {
                status: *status,
                body: body.clone(),
                same_path: true,
            })
        }
    }

    #[test]
    fn status_requires_exact_profile_or_direct_not_found() {
        let classify = |status, body: &str, same_path| {
            classify_profile_status(
                &Response {
                    status,
                    body: body.to_owned(),
                    same_path,
                },
                "42",
            )
        };
        let profile = r#"<h2 class="page-heading kuenstlername">Fixture</h2><script>advertId: replaceWithDefault("42", "")</script>"#;
        assert_eq!(classify(200, profile, true).unwrap(), ("ACTIVE", 200));
        assert_eq!(classify(404, "", true).unwrap(), ("UNAVAILABLE", 404));
        assert_eq!(classify(410, "", true).unwrap(), ("UNAVAILABLE", 410));
        assert!(classify(404, "", false).is_err());
        assert!(classify(404, "<title>Just a moment</title>", true).is_err());
        assert!(classify(410, "ich bin über 18 jahre", true).is_err());
        assert!(classify(403, "", true).is_err());
        assert!(classify(500, "", true).is_err());
        assert!(classify(200, profile, false).is_err());
        assert!(classify(200, "<title>Pruefung</title>", true).is_err());
        assert!(classify(200, &profile.replace("42", "43"), true).is_err());
    }

    fn location() -> &'static str {
        r#"{"results":[{"slug":"leipzig","name":"Leipzig"}]}"#
    }

    fn card(id: u32) -> String {
        format!(
            "<div class='ladies-card'><a class='card-link' data-ref-id='{id}' href='/sex-anzeigen/huren-hostessen/{id}'></a><span class='card-name'>Name {id}</span><span class='card-city'>Leipzig</span></div>"
        )
    }

    fn with_city(mock: Mock) -> Mock {
        mock.with(
            "https://www.ladies.de/api/location?searchString=Leipzig&searchAddAlleRegionen=false",
            200,
            location(),
        )
    }

    #[test]
    fn cancelled_search_stops_before_any_network_request() {
        let control = RequestControl::default();
        control.cancel();
        assert!(matches!(
            fetch_search_controlled(&Mock::default(), &SearchRequest::for_test(), Some(&control)),
            Err(CoreError::Source(reason)) if reason == "Operation cancelled"
        ));
    }

    #[test]
    fn location_api_uses_title_case_keys() {
        let client = Mock::default().with(
            "https://www.ladies.de/api/location?searchString=Leipzi&searchAddAlleRegionen=false",
            200,
            r#"[{"Name":"Leipzig","Slug":"leipzig","Type":"top-ort","LocationId":42}]"#,
        );
        let (slug, display) = resolve_location(&client, "Leipzi", None);
        assert_eq!(slug, "leipzig");
        assert_eq!(display, "Leipzig");
    }

    #[test]
    fn cards_and_search_config_accept_observed_source_markup() {
        // Synthetic data preserving observed HTML and metadata shapes.
        let html = r#"<div class="card-gallery-premium ladies-card top-teaser">
            <a class="card-link" data-owg-id="9988" data-ref-id="9988"
               href="/fkk-saunaclubs/test-studio"></a>
            <div class="card-name card-text"><span>Studio</span></div></div>
            <div class="card-gallery-premium ladies-card">
            <a class="card-link" data-owg-id="12345" data-ref-id="12345"
               href="/sex-anzeigen/huren-hostessen/beispiel-12345"></a>
            <div class="card-name card-text"><span>Beispiel</span></div>
            <div class="card-city card-text"><span>Leipzig</span></div></div>
            totalPages: Number.parseInt(replaceWithDefault("8", 1)),
            advertCount: Number.parseInt(replaceWithDefault("203", 1)),
            distanceSearched: Number.parseInt(replaceWithDefault("20", 1))"#;
        let cards = parse::parse_cards(html);
        assert_eq!(cards.len(), 2);
        assert_eq!(cards[0].advert_id, "9988");
        assert_eq!(cards[0].category, "fkk saunaclubs");
        assert_eq!(cards[1].advert_id, "12345");
        assert_eq!(parse::parse_config(html, "totalPages"), Some(8));
        assert_eq!(parse::parse_config(html, "advertCount"), Some(203));
        assert_eq!(parse::parse_config(html, "distanceSearched"), Some(20));
    }

    #[test]
    fn recovers_first_page_from_recorded_api_contract_if_html_has_no_cards() {
        let request = SearchRequest::for_test();
        let payload = json!({
            "pagination":{"currentPage":1,"totalPages":2},
            "advertCount":2,
            "distanceSearched":"20",
            "content":card(12345),
        });
        let client = with_city(
            Mock::default()
                .with(
                    &search_url("leipzig", 20, 1, "", false),
                    200,
                    "<html><title>Search unavailable</title></html>",
                )
                .with(
                    &search_url("leipzig", 20, 1, "", true),
                    200,
                    &payload.to_string(),
                ),
        );
        let result = fetch_search_mode(&client, &request, None, true).unwrap();
        assert_eq!(result.cards.len(), 1);
        assert!(result.radius_verified);
        assert!(result.partial);
        assert_eq!(result.total_pages, 2);
        assert_eq!(result.fetched_pages, 1);
    }

    #[test]
    fn rejected_html_and_invalid_api_cannot_create_false_search_results() {
        let payload = json!({
            "pagination":{"currentPage":1,"totalPages":1},
            "advertCount":5,
            "distanceSearched":"20",
            "content":"<div class='challenge'>Access check</div>",
        });
        let client = with_city(
            Mock::default()
                .with(
                    &search_url("leipzig", 20, 1, "", false),
                    200,
                    "<html><title>Checking your browser</title></html>",
                )
                .with(
                    &search_url("leipzig", 20, 1, "", true),
                    200,
                    &payload.to_string(),
                ),
        );
        let err = fetch_search_using(&client, &SearchRequest::for_test())
            .err()
            .expect("invalid HTML must fail");
        assert!(format!("{err}").contains("HTML oder API"));
    }

    #[test]
    fn api_page_one_with_unverified_radius_is_rejected() {
        let payload = json!({
            "pagination":{"currentPage":1,"totalPages":1},
            "advertCount":1,
            "content":card(12345),
        });
        let client = with_city(
            Mock::default()
                .with(
                    &search_url("leipzig", 20, 1, "", false),
                    200,
                    "<html><title>Unavailable</title></html>",
                )
                .with(
                    &search_url("leipzig", 20, 1, "", true),
                    200,
                    &payload.to_string(),
                ),
        );
        assert!(fetch_search_using(&client, &SearchRequest::for_test()).is_err());
    }

    #[test]
    fn redirect_target_preserves_validated_get_and_rejects_external_hosts() {
        let origin = Url::parse("https://www.ladies.de/leipzig/sex-anzeigen").unwrap();
        assert_eq!(
            redirect_target(&origin, 302, Some("/jugendschutz?session=1"), 0)
                .unwrap()
                .unwrap()
                .as_str(),
            "https://www.ladies.de/jugendschutz?session=1",
        );
        assert_eq!(
            redirect_target(&origin, 302, Some("https://ladies.de/path"), 1)
                .unwrap()
                .unwrap()
                .host_str(),
            Some("ladies.de"),
        );
        assert!(redirect_target(&origin, 302, Some("https://evil.example/path"), 0).is_err());
        assert!(redirect_target(&origin, 302, Some("http://www.ladies.de/path"), 0).is_err());
        assert!(redirect_target(&origin, 302, Some("/path"), 5).is_err());
        assert!(
            redirect_target(&origin, 304, Some("/not-a-redirect"), 0)
                .unwrap()
                .is_none()
        );
        assert!(redirect_target(&origin, 302, None, 0).unwrap().is_none());
    }

    #[test]
    fn rejected_redirect_does_not_leak_response_html_to_debug_log() {
        let directory = tempfile::tempdir().unwrap();
        let log = Diagnostics::new(directory.path().join("ladies.sqlite").to_str().unwrap());
        log.set_debug(true);
        let html = "<html><body>Alter prüfen – Weiterleitung</body></html>";
        let result = check_redirect(&log, "/leipzig/sex-anzeigen", "/jugendschutz", 200, html);
        assert!(matches!(result, Err(CoreError::Source(_))));
        let saved =
            std::fs::read_to_string(directory.path().join("diagnostics/ladies-debug.log")).unwrap();
        assert!(saved.contains("body discarded stage=unexpected_redirect"));
        assert!(!saved.contains(html));
        assert!(
            check_redirect(
                &log,
                "/leipzig/sex-anzeigen",
                "/leipzig/sex-anzeigen",
                200,
                html
            )
            .is_ok()
        );
    }

    #[test]
    fn verified_radius_transition_is_complete_only_with_matching_count() {
        for (count, partial) in [(2, false), (5, true)] {
            let first = format!(
                "{} totalPages: Number.parseInt(replaceWithDefault(\"3\", 1)), \
                 advertCount: Number.parseInt(replaceWithDefault(\"{count}\", 1)), \
                 distanceSearched: Number.parseInt(replaceWithDefault(\"20\", 1))",
                card(1)
            );
            let transition = r#"<div hidden id="page-section-3" data-page="3"></div>
                <h3>2 Anzeigen im Umkreis bis 20 km</h3>
                <div class="card-gallery-standard affiliate-card ladies-card">
                    <p class="card-name">&nbsp;</p><p class="card-city">&nbsp;</p>
                </div>
                <lds-button id="load-adverts-next-distance" data-next-distance="30"></lds-button>"#;
            let client = with_city(
                Mock::default()
                    .with(&search_url("leipzig", 20, 1, "", false), 200, &first)
                    .with(
                        &search_url("leipzig", 20, 2, "", true),
                        200,
                        &json!({"content":card(2), "distanceSearched":20}).to_string(),
                    )
                    .with(
                        &search_url("leipzig", 20, 3, "", true),
                        200,
                        &json!({"content":transition, "distanceSearched":20}).to_string(),
                    ),
            );
            let result = fetch_search_using(&client, &SearchRequest::for_test()).unwrap();
            assert_eq!(result.cards.len(), 2);
            assert_eq!(result.server_count, Some(count));
            assert_eq!(result.fetched_pages, 3);
            assert_eq!(result.total_pages, 3);
            assert!(result.radius_boundary_stopped);
            assert!(result.radius_verified);
            assert_eq!(result.partial, partial, "source count: {count}");
        }
    }

    #[test]
    fn radius_transition_in_page_two_probe_is_not_a_parser_error() {
        let first = format!(
            "{} distanceSearched: Number.parseInt(replaceWithDefault(\"20\", 1))",
            card(1)
        );
        let transition = r#"<div hidden id="page-section-2" data-page="2"></div>
            <div class="affiliate-card ladies-card"><p class="card-name">&nbsp;</p></div>
            <lds-button id="load-adverts-next-distance" data-next-distance="30"></lds-button>"#;
        let client = with_city(
            Mock::default()
                .with(&search_url("leipzig", 20, 1, "", false), 200, &first)
                .with(
                    &search_url("leipzig", 20, 2, "", true),
                    200,
                    &json!({"content":transition, "distanceSearched":20,
                            "pagination":{"totalPages":2}})
                    .to_string(),
                ),
        );
        let result = fetch_search_using(&client, &SearchRequest::for_test()).unwrap();
        assert_eq!(result.cards.len(), 1);
        assert_eq!(result.fetched_pages, 2);
        assert!(result.partial && result.radius_boundary_stopped);
    }

    #[test]
    fn unknown_markup_with_radius_button_still_fails_closed() {
        let first = format!(
            "{} totalPages: Number.parseInt(replaceWithDefault(\"2\", 1)), \
             distanceSearched: Number.parseInt(replaceWithDefault(\"20\", 1))",
            card(1)
        );
        let invalid = r#"<div hidden id="page-section-2" data-page="2"></div>
            <div class="ladies-card"><a href="/sex-anzeigen/new-format">Changed card</a></div>
            <lds-button id="load-adverts-next-distance" data-next-distance="30"></lds-button>"#;
        let client = with_city(
            Mock::default()
                .with(&search_url("leipzig", 20, 1, "", false), 200, &first)
                .with(
                    &search_url("leipzig", 20, 2, "", true),
                    200,
                    &json!({"content":invalid, "distanceSearched":20}).to_string(),
                ),
        );
        assert!(fetch_search_using(&client, &SearchRequest::for_test()).is_err());
    }

    #[test]
    fn real_cards_on_a_page_with_radius_button_are_not_dropped() {
        let first = format!(
            "{} totalPages: Number.parseInt(replaceWithDefault(\"2\", 1)), \
             advertCount: Number.parseInt(replaceWithDefault(\"2\", 1)), \
             distanceSearched: Number.parseInt(replaceWithDefault(\"20\", 1))",
            card(1)
        );
        let html = format!(
            "{}<lds-button id='load-adverts-next-distance' data-next-distance='30'></lds-button>",
            card(2)
        );
        let client = with_city(
            Mock::default()
                .with(&search_url("leipzig", 20, 1, "", false), 200, &first)
                .with(
                    &search_url("leipzig", 20, 2, "", true),
                    200,
                    &json!({"content":html, "distanceSearched":20}).to_string(),
                ),
        );
        let result = fetch_search_using(&client, &SearchRequest::for_test()).unwrap();
        assert_eq!(result.cards.len(), 2);
        assert!(!result.partial);
        assert!(!result.radius_boundary_stopped);
    }
    #[test]
    fn exact_radius_pagination_deduplicates_and_is_complete() {
        let first = format!(
            "{} totalPages: Number.parseInt(replaceWithDefault(\"3\", 1)), distanceSearched: Number.parseInt(replaceWithDefault(\"20\",1))",
            card(1)
        );
        let client = with_city(
            Mock::default()
                .with(&search_url("leipzig", 20, 1, "", false), 200, &first)
                .with(
                    &search_url("leipzig", 20, 2, "", true),
                    200,
                    &json!({"content": format!("{}{}", card(2),card(1)), "distanceSearched":20})
                        .to_string(),
                )
                .with(
                    &search_url("leipzig", 20, 3, "", true),
                    200,
                    &json!({"content": card(3), "distanceSearched":20}).to_string(),
                ),
        );
        let found = fetch_search_using(&client, &SearchRequest::for_test()).unwrap();
        assert_eq!(
            found
                .cards
                .iter()
                .map(|card| card.advert_id.as_str())
                .collect::<Vec<_>>(),
            vec!["1", "2", "3"]
        );
        assert_eq!(found.total_pages, 3);
        assert_eq!(found.fetched_pages, 3);
        assert!(found.radius_verified);
        assert!(!found.partial);
    }

    #[test]
    fn stops_before_importing_auto_expanded_radius_cards() {
        let first = format!(
            "{} totalPages: Number.parseInt(replaceWithDefault(\"3\", 1))",
            card(1)
        );
        let client = with_city(
            Mock::default()
                .with(&search_url("leipzig", 20, 1, "", false), 200, &first)
                .with(
                    &search_url("leipzig", 20, 2, "", true),
                    200,
                    &json!({"content": card(2), "distanceSearched":50}).to_string(),
                ),
        );
        let found = fetch_search_using(&client, &SearchRequest::for_test()).unwrap();
        assert_eq!(found.cards.len(), 1);
        assert!(found.partial && found.radius_boundary_stopped);
    }

    #[test]
    fn page_one_radius_expansion_fails_instead_of_saving_wrong_results() {
        let first = format!(
            "{} distanceSearched: Number.parseInt(replaceWithDefault(\"50\", 1))",
            card(1)
        );
        let client =
            with_city(Mock::default().with(&search_url("leipzig", 20, 1, "", false), 200, &first));
        assert!(fetch_search_using(&client, &SearchRequest::for_test()).is_err());
    }

    #[test]
    fn invalid_radius_metadata_never_silently_passes() {
        assert!(!distance_matches(
            &json!({"distanceSearched":"unknown"}),
            20
        ));
        assert!(!distance_matches(&json!({"distanceSearched":null}), 20));
        assert!(distance_matches(&json!({"content":"ok"}), 20));
    }

    #[test]
    fn server_count_mismatch_is_reported_as_partial() {
        let first = format!(
            "{} totalPages: Number.parseInt(replaceWithDefault(\"1\", 1)), advertCount: Number.parseInt(replaceWithDefault(\"2\", 1)), distanceSearched: Number.parseInt(replaceWithDefault(\"20\", 1))",
            card(1)
        );
        let client =
            with_city(Mock::default().with(&search_url("leipzig", 20, 1, "", false), 200, &first));
        let found = fetch_search_using(&client, &SearchRequest::for_test()).unwrap();
        assert_eq!(found.cards.len(), 1);
        assert_eq!(found.server_count, Some(2));
        assert!(found.radius_verified);
        assert_eq!(found.fetched_pages, found.total_pages);
        assert!(found.partial);
    }

    #[test]
    fn first_page_404_is_empty_and_missing_metadata_probes_page_two() {
        let empty =
            with_city(Mock::default().with(&search_url("leipzig", 20, 1, "", false), 404, ""));
        let found = fetch_search_using(&empty, &SearchRequest::for_test()).unwrap();
        assert!(found.cards.is_empty());
        assert_eq!(found.total_pages, 0);
        assert_eq!(found.server_count, Some(0));
        assert!(!found.radius_verified);
        assert!(!found.partial);
        let fallback = with_city(Mock::default()
            .with(&search_url("leipzig",20,1,"",false), 200, &card(1))
            .with(&search_url("leipzig",20,2,"",true), 200,
                &json!({"content": card(2), "distanceSearched":"20", "pagination":{"totalPages":2}}).to_string()));
        let result = fetch_search_using(&fallback, &SearchRequest::for_test()).unwrap();
        assert_eq!(result.cards.len(), 2);
    }

    #[test]
    fn total_pages_without_count_never_turns_invalid_card_markup_into_empty_results() {
        let html = r#"<div class="ladies-card"><a class="unknown-card" href="/something"></a></div>
            totalPages: Number.parseInt(replaceWithDefault("1", 1))"#;
        let client = with_city(
            Mock::default()
                .with(&search_url("leipzig", 20, 1, "", false), 200, html)
                .with(&search_url("leipzig", 20, 1, "", true), 404, ""),
        );
        assert!(matches!(
            fetch_search_using(&client, &SearchRequest::for_test()),
            Err(CoreError::Source(_))
        ));
    }

    #[test]
    fn explicit_zero_advert_count_can_be_empty() {
        let html = r#"advertCount: Number.parseInt(replaceWithDefault("0", 0))
          totalPages: Number.parseInt(replaceWithDefault("1", 1))
          distanceSearched: Number.parseInt(replaceWithDefault("20", 20))"#;
        let client =
            with_city(Mock::default().with(&search_url("leipzig", 20, 1, "", false), 200, html));
        let result = fetch_search_using(&client, &SearchRequest::for_test()).unwrap();
        assert!(result.cards.is_empty());
        assert!(!result.partial);
        assert!(result.radius_verified);
    }

    #[test]
    fn absent_radius_is_explicitly_unverified_and_incomplete() {
        let first = format!(
            "{} totalPages: Number.parseInt(replaceWithDefault(\"2\",1))",
            card(1)
        );
        let client = with_city(
            Mock::default()
                .with(&search_url("leipzig", 20, 1, "", false), 200, &first)
                .with(
                    &search_url("leipzig", 20, 2, "", true),
                    200,
                    &json!({"content":card(2)}).to_string(),
                ),
        );
        let result = fetch_search_using(&client, &SearchRequest::for_test()).unwrap();
        assert_eq!(result.cards.len(), 2);
        assert!(result.partial);
        assert!(!result.radius_verified);
    }

    #[test]
    fn html_api_parser_drift_does_not_commit_silent_missing_page() {
        let first = format!(
            "{} totalPages: Number.parseInt(replaceWithDefault(\"2\",1))
             distanceSearched: Number.parseInt(replaceWithDefault(\"20\",1))",
            card(1)
        );
        let client = with_city(
            Mock::default()
                .with(&search_url("leipzig", 20, 1, "", false), 200, &first)
                .with(
                    &search_url("leipzig", 20, 2, "", true),
                    200,
                    &json!({"content":"<div class='unknown-listing'>New</div>","distanceSearched":20}).to_string(),
                )
        );
        assert!(fetch_search_using(&client, &SearchRequest::for_test()).is_err());
    }

    #[test]
    fn regular_search_loads_more_than_fifty_source_pages() {
        let first = format!(
            "{} totalPages: Number.parseInt(replaceWithDefault(\"55\", 1)), advertCount: Number.parseInt(replaceWithDefault(\"55\", 1)), distanceSearched: Number.parseInt(replaceWithDefault(\"20\", 1))",
            card(1)
        );
        let mut mock = Mock::default().with(&search_url("leipzig", 20, 1, "", false), 200, &first);
        for page in 2..=55 {
            mock = mock.with(
                &search_url("leipzig", 20, page, "", true),
                200,
                &json!({"content": card(page), "distanceSearched":20,
                    "pagination":{"currentPage":page,"totalPages":55}})
                .to_string(),
            );
        }
        let result = fetch_search_using(&with_city(mock), &SearchRequest::for_test()).unwrap();
        assert_eq!(result.cards.len(), 55);
        assert_eq!(result.fetched_pages, 55);
        assert!(!result.partial);
    }

    #[test]
    fn repeated_or_empty_page_stops_with_partial_results() {
        let first = format!(
            "{} totalPages: Number.parseInt(replaceWithDefault(\"4294967295\", 1)), distanceSearched: Number.parseInt(replaceWithDefault(\"20\", 1))",
            card(1)
        );
        for content in [card(1), String::new()] {
            let client = with_city(
                Mock::default()
                    .with(&search_url("leipzig", 20, 1, "", false), 200, &first)
                    .with(
                        &search_url("leipzig", 20, 2, "", true),
                        200,
                        &json!({"content":content,"distanceSearched":20}).to_string(),
                    ),
            );
            let found = fetch_search_using(&client, &SearchRequest::for_test()).unwrap();
            assert!(found.partial);
            assert_eq!(found.cards.len(), 1);
            assert_eq!(found.fetched_pages, 2);
        }
    }

    #[test]
    fn incorrect_current_page_is_not_ingested() {
        let first = format!(
            "{} totalPages: Number.parseInt(replaceWithDefault(\"3\", 1)), distanceSearched: Number.parseInt(replaceWithDefault(\"20\", 1))",
            card(1)
        );
        let client = with_city(
            Mock::default()
                .with(&search_url("leipzig", 20, 1, "", false), 200, &first)
                .with(
                    &search_url("leipzig", 20, 2, "", true),
                    200,
                    &json!({"content":card(2),"distanceSearched":20,
                        "pagination":{"currentPage":1,"totalPages":3}})
                    .to_string(),
                ),
        );
        let result = fetch_search_using(&client, &SearchRequest::for_test()).unwrap();
        assert!(result.partial);
        assert_eq!(result.cards.len(), 1);
    }

    #[test]
    fn contradictory_source_counts_and_missing_followup_are_partial() {
        let first = format!(
            "{} totalPages: Number.parseInt(replaceWithDefault(\"3\", 1)), advertCount: Number.parseInt(replaceWithDefault(\"1\", 1)), distanceSearched: Number.parseInt(replaceWithDefault(\"20\", 1))",
            card(1)
        );
        let client = with_city(
            Mock::default()
                .with(&search_url("leipzig", 20, 1, "", false), 200, &first)
                .with(
                    &search_url("leipzig", 20, 2, "", true),
                    200,
                    &json!({"content":card(2),"distanceSearched":20,"advertCount":3}).to_string(),
                ),
        );
        let result = fetch_search_using(&client, &SearchRequest::for_test()).unwrap();
        assert!(result.partial);
        assert_eq!(result.fetched_pages, 2);
        let missing = with_city(
            Mock::default()
                .with(&search_url("leipzig", 20, 1, "", false), 200, &first)
                .with(&search_url("leipzig", 20, 2, "", true), 404, ""),
        );
        let result = fetch_search_using(&missing, &SearchRequest::for_test()).unwrap();
        assert!(result.partial);
        assert_eq!(result.cards.len(), 1);
    }

    #[test]
    fn cancel_during_pagination_never_returns_a_persistable_search() {
        struct Cancelling<'a> {
            mock: Mock,
            control: &'a RequestControl,
        }
        impl Transport for Cancelling<'_> {
            fn get(&self, url: &str) -> Result<Response, CoreError> {
                let response = self.mock.get(url)?;
                if url.ends_with("page=2") {
                    self.control.cancel();
                }
                Ok(response)
            }
        }
        let first = format!(
            "{} totalPages: Number.parseInt(replaceWithDefault(\"3\", 1)), distanceSearched: Number.parseInt(replaceWithDefault(\"20\", 1))",
            card(1)
        );
        let mock = with_city(
            Mock::default()
                .with(&search_url("leipzig", 20, 1, "", false), 200, &first)
                .with(
                    &search_url("leipzig", 20, 2, "", true),
                    200,
                    &json!({"content":card(2),"distanceSearched":20}).to_string(),
                ),
        );
        let control = RequestControl::default();
        let client = Cancelling {
            mock,
            control: &control,
        };
        assert!(matches!(
            fetch_search_controlled(&client, &SearchRequest::for_test(), Some(&control)),
            Err(CoreError::Source(reason)) if reason == "Operation cancelled"
        ));
    }

    #[test]
    fn missing_or_invalid_page_total_remains_partial_after_single_probe() {
        for pages in [json!(null), json!(0), json!("invalid")] {
            let first = format!(
                "{} distanceSearched: Number.parseInt(replaceWithDefault(\"20\", 1))",
                card(1)
            );
            let client = with_city(
                Mock::default()
                    .with(&search_url("leipzig", 20, 1, "", false), 200, &first)
                    .with(
                        &search_url("leipzig", 20, 2, "", true),
                        200,
                        &json!({"content":card(2),"distanceSearched":20,
                            "pagination":{"totalPages":pages}})
                        .to_string(),
                    ),
            );
            let found = fetch_search_using(&client, &SearchRequest::for_test()).unwrap();
            assert!(found.partial);
            assert_eq!(found.cards.len(), 2);
            assert_eq!(found.fetched_pages, 2);
        }
    }
}
