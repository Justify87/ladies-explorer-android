pub(crate) mod filter;
mod network;
mod parse;
mod storage;

use crate::{
    CoreError, LadiesCore, diagnostics::Diagnostics, http_capture::HttpRecorder,
    operation::RequestControl,
};
use std::sync::Arc;
use std::time::Instant;

#[derive(Clone)]
pub(crate) struct SourceSession(Arc<network::SourceHttp>);

impl SourceSession {
    pub(crate) fn new(
        diagnostics: Arc<Diagnostics>,
        recorder: Arc<HttpRecorder>,
    ) -> Result<Self, CoreError> {
        network::SourceHttp::new(diagnostics, recorder).map(|http| Self(Arc::new(http)))
    }
}

#[derive(Debug, Clone, PartialEq, Eq, serde::Serialize, serde::Deserialize, uniffi::Record)]
pub struct SearchRequest {
    pub city: String,
    pub radius_km: u32,
    pub category: String,
    pub age_min: u32,
    pub age_max: u32,
    pub height_min: u32,
    pub height_max: u32,
    pub filters_json: String,
}

#[derive(Debug, Clone)]
pub(crate) struct SearchCard {
    pub listing_id: i64,
    pub person_id: i64,
    pub advert_id: String,
    pub name: String,
    pub city: String,
    pub profile_url: String,
    pub thumbnail_url: Option<String>,
    pub has_video: bool,
    pub has_ai_content: bool,
}

#[derive(Debug, Clone, uniffi::Record)]
pub struct SearchResponse {
    pub query: SearchRequest,
    pub local: crate::saved_search::LocalVisibility,
    pub search_run_id: i64,
    pub city: String,
    pub requested_radius_km: u32,
    pub server_count: Option<u32>,
    pub total_pages: u32,
    pub fetched_pages: u32,
    pub partial: bool,
    pub radius_boundary_stopped: bool,
    pub radius_verified: bool,
}

#[derive(Debug, Clone, uniffi::Record)]
pub struct SearchPageStep {
    pub response: SearchResponse,
    pub current_page: u32,
    pub total_pages: u32,
    pub has_more: bool,
}

#[derive(Debug, Clone)]
pub(crate) struct SearchResult {
    pub run: SearchResponse,
    pub profiles: Vec<SearchCard>,
}

struct SavedSearchTarget {
    id: String,
    stored_definition: String,
    version: i64,
}

struct ActiveSearchSession {
    request: SearchRequest,
    local: crate::saved_search::LocalVisibility,
    saved_search: Option<SavedSearchTarget>,
    response: SearchResponse,
    pagination: Option<network::PaginationState>,
    profiles: Vec<SearchCard>,
    next_position: i64,
}

enum SearchSessionState {
    NotStarted {
        query: SearchRequest,
        local: crate::saved_search::LocalVisibility,
        saved_search_id: Option<String>,
    },
    InProgress(ActiveSearchSession),
    Finished(SearchPageStep),
    FailedFirstPage,
}

#[derive(uniffi::Object)]
pub struct SearchSession {
    db: Arc<std::sync::Mutex<rusqlite::Connection>>,
    diagnostics: Arc<Diagnostics>,
    source_session: SourceSession,
    state: std::sync::Mutex<SearchSessionState>,
}

pub(crate) fn start_search_session(
    core: &LadiesCore,
    query: SearchRequest,
    local: crate::saved_search::LocalVisibility,
    saved_search_id: Option<String>,
) -> Arc<SearchSession> {
    Arc::new(SearchSession {
        db: Arc::clone(&core.db),
        diagnostics: Arc::clone(&core.diagnostics),
        source_session: core.source_session.clone(),
        state: std::sync::Mutex::new(SearchSessionState::NotStarted {
            query,
            local,
            saved_search_id,
        }),
    })
}

#[uniffi::export]
impl SearchSession {
    pub fn fetch_first_page(
        &self,
        control: Arc<RequestControl>,
    ) -> Result<SearchPageStep, CoreError> {
        self.diagnostics
            .timed("SEARCH", "search_session_first_page", || {
                self.fetch_first_page_with_transport(self.source_session.0.as_ref(), &control)
            })
    }

    pub fn fetch_next_page(
        &self,
        control: Arc<RequestControl>,
    ) -> Result<SearchPageStep, CoreError> {
        self.diagnostics
            .timed("SEARCH", "search_session_next_page", || {
                self.fetch_next_page_with_transport(self.source_session.0.as_ref(), &control)
            })
    }

    pub fn finish_partial(&self) -> Result<SearchPageStep, CoreError> {
        let mut state = self
            .state
            .lock()
            .map_err(|e| CoreError::Storage(e.to_string()))?;
        match &*state {
            SearchSessionState::Finished(step) => Ok(step.clone()),
            SearchSessionState::NotStarted { .. } | SearchSessionState::FailedFirstPage => Err(
                CoreError::InvalidInput("No committed search page to finalize".into()),
            ),
            SearchSessionState::InProgress(active) => {
                let meta = storage::RunProgressMeta {
                    server_count: active.response.server_count,
                    total_pages: active.response.total_pages,
                    fetched_pages: active.response.fetched_pages,
                    partial: true,
                    radius_boundary_stopped: active.response.radius_boundary_stopped,
                    radius_verified: active.response.radius_verified,
                    finished: true,
                };
                let mut db = self
                    .db
                    .lock()
                    .map_err(|e| CoreError::Storage(e.to_string()))?;
                storage::finish_search_run(
                    &mut db,
                    active.response.search_run_id,
                    &active.request,
                    &meta,
                )?;
                if let Some(target) = &active.saved_search {
                    crate::saved_search::record_incomplete_in(
                        &db,
                        &target.id,
                        target.version,
                        &target.stored_definition,
                    )?;
                }
                let mut response = active.response.clone();
                response.partial = true;
                let step = SearchPageStep {
                    current_page: response.fetched_pages,
                    total_pages: response.total_pages,
                    has_more: false,
                    response,
                };
                self.diagnostics.event(
                    "SEARCH",
                    format!(
                        "Search finalized partial run={} pages={}/{}",
                        step.response.search_run_id, step.current_page, step.total_pages
                    ),
                );
                *state = SearchSessionState::Finished(step.clone());
                Ok(step)
            }
        }
    }
}

impl SearchSession {
    fn lock_db(&self) -> Result<std::sync::MutexGuard<'_, rusqlite::Connection>, CoreError> {
        self.db
            .lock()
            .map_err(|e| CoreError::Storage(e.to_string()))
    }

    fn fetch_first_page_with_transport<T: network::Transport>(
        &self,
        client: &T,
        control: &RequestControl,
    ) -> Result<SearchPageStep, CoreError> {
        let mut state = self
            .state
            .lock()
            .map_err(|e| CoreError::Storage(e.to_string()))?;
        let (query, local, saved_search_id) = match &*state {
            SearchSessionState::NotStarted {
                query,
                local,
                saved_search_id,
            } => (query.clone(), local.clone(), saved_search_id.clone()),
            _ => {
                return Err(CoreError::InvalidInput(
                    "Search session already started".into(),
                ));
            }
        };
        control.check()?;
        let (request, local, saved_search) = if let Some(id) = saved_search_id {
            let db = self.lock_db()?;
            let (stored_definition, version, decoded) =
                crate::saved_search::definition_in(&db, &id)?;
            (
                decoded.query,
                decoded.local,
                Some(SavedSearchTarget {
                    id,
                    stored_definition,
                    version,
                }),
            )
        } else {
            crate::saved_search::validate_local(&local)?;
            (query, local, None)
        };
        filter::validate_request(&request)?;
        control.check()?;
        let first = match network::fetch_first_page_with(client, &request, Some(control), false) {
            Ok(first) => first,
            Err(error) => {
                *state = SearchSessionState::FailedFirstPage;
                self.diagnostics
                    .event("SEARCH", format!("Search page 1 fetch failed: {error}"));
                return Err(error);
            }
        };
        control.check()?;
        let meta = storage::RunProgressMeta {
            server_count: first.server_count,
            total_pages: first.total_pages,
            fetched_pages: first.fetched_pages,
            partial: first.partial,
            radius_boundary_stopped: first.radius_boundary_stopped,
            radius_verified: first.radius_verified,
            finished: !first.has_more,
        };
        let mut db = self.lock_db()?;
        let mut saved = match storage::save_search_page(
            &mut db,
            &request,
            first.city,
            &first.city_slug,
            &first.cards,
            meta,
            Some(control),
        ) {
            Ok(saved) => saved,
            Err(error) => {
                *state = SearchSessionState::FailedFirstPage;
                self.diagnostics
                    .event("STORAGE", format!("Search page 1 save failed: {error}"));
                return Err(error);
            }
        };
        saved.run.local = local.clone();
        let step = SearchPageStep {
            response: saved.run.clone(),
            current_page: saved.run.fetched_pages,
            total_pages: saved.run.total_pages,
            has_more: first.has_more,
        };
        if !first.has_more {
            if let Some(target) = &saved_search {
                finalize_saved_search(&mut db, target, &mut saved, local, Some(control))?;
            }
            *state = SearchSessionState::Finished(step.clone());
        } else {
            let next_position = (saved.profiles.len() as i64) + 1;
            *state = SearchSessionState::InProgress(ActiveSearchSession {
                request,
                local,
                saved_search,
                response: saved.run,
                pagination: first.pagination,
                profiles: saved.profiles,
                next_position,
            });
        }
        Ok(step)
    }

    fn fetch_next_page_with_transport<T: network::Transport>(
        &self,
        client: &T,
        control: &RequestControl,
    ) -> Result<SearchPageStep, CoreError> {
        let mut state = self
            .state
            .lock()
            .map_err(|e| CoreError::Storage(e.to_string()))?;
        let active = match &mut *state {
            SearchSessionState::InProgress(active) => active,
            SearchSessionState::Finished(step) => return Ok(step.clone()),
            SearchSessionState::NotStarted { .. } | SearchSessionState::FailedFirstPage => {
                return Err(CoreError::InvalidInput(
                    "Search session has not committed page 1".into(),
                ));
            }
        };
        control.check()?;
        let mut next_pagination = active.pagination.clone().ok_or_else(|| {
            CoreError::InvalidInput("Search session has no remaining pages".into())
        })?;
        let outcome = network::fetch_next_page_with(client, &mut next_pagination, Some(control))?;
        let meta = storage::RunProgressMeta {
            server_count: outcome.server_count,
            total_pages: outcome.total_pages,
            fetched_pages: outcome.fetched_pages,
            partial: outcome.partial,
            radius_boundary_stopped: outcome.radius_boundary_stopped,
            radius_verified: outcome.radius_verified,
            finished: !outcome.has_more,
        };
        let mut db = self.lock_db()?;
        let new_profiles = storage::append_search_page(
            &mut db,
            active.response.search_run_id,
            &active.request,
            active.next_position,
            &outcome.new_cards,
            &meta,
            Some(control),
        )?;
        // Commit succeeded: advance in-memory state to match SQLite.
        active.next_position += new_profiles.len() as i64;
        active.profiles.extend(new_profiles);
        active.response.server_count = outcome.server_count;
        active.response.total_pages = outcome.total_pages;
        active.response.fetched_pages = outcome.fetched_pages;
        active.response.partial = outcome.partial;
        active.response.radius_boundary_stopped = outcome.radius_boundary_stopped;
        active.response.radius_verified = outcome.radius_verified;
        active.pagination = outcome.has_more.then_some(next_pagination);
        let step = SearchPageStep {
            response: active.response.clone(),
            current_page: outcome.current_page,
            total_pages: outcome.total_pages,
            has_more: outcome.has_more,
        };
        if !outcome.has_more {
            if let Some(target) = &active.saved_search {
                let mut final_result = SearchResult {
                    run: active.response.clone(),
                    profiles: active.profiles.clone(),
                };
                finalize_saved_search(
                    &mut db,
                    target,
                    &mut final_result,
                    active.local.clone(),
                    Some(control),
                )?;
            }
            *state = SearchSessionState::Finished(step.clone());
        }
        Ok(step)
    }
}

fn finalize_saved_search(
    db: &mut rusqlite::Connection,
    target: &SavedSearchTarget,
    result: &mut SearchResult,
    local: crate::saved_search::LocalVisibility,
    control: Option<&RequestControl>,
) -> Result<(), CoreError> {
    if !result.run.partial && result.run.radius_verified {
        crate::saved_search::apply_local_visibility_in(db, result, local)?;
        crate::saved_search::persist_results_in(
            db,
            &target.id,
            result,
            &target.stored_definition,
            target.version,
            control,
        )?;
    } else {
        crate::saved_search::record_incomplete_in(
            db,
            &target.id,
            target.version,
            &target.stored_definition,
        )?;
    }
    Ok(())
}

#[derive(Debug, Clone, serde::Serialize)]
pub(crate) struct MediaReference {
    pub url: String,
    pub kind: String,
    pub position: u32,
    pub role: String,
    pub variant: Option<String>,
    pub revision_token: Option<String>,
}

#[derive(Debug, Clone, uniffi::Record)]
pub struct ProfileResponse {
    pub listing_id: i64,
    pub snapshot_id: i64,
    pub name: String,
    pub city: String,
    pub description: String,
    pub postal_code: Option<String>,
    pub phone_display: Option<String>,
    pub published_at: Option<String>,
}

#[derive(Debug)]
pub(crate) struct ProfileObservation {
    pub snapshot_id: i64,
    pub new_snapshot: bool,
}

#[derive(Debug, Clone)]
struct Card {
    advert_id: String,
    name: String,
    city: String,
    category: String,
    profile_url: String,
    thumbnail_url: Option<String>,
    has_video: bool,
    is_premium: bool,
    has_ai_content: bool,
    has_18plus: bool,
    has_stars: bool,
}

#[derive(Debug, Clone)]
struct Profile {
    advert_id: String,
    name: String,
    city: String,
    description: String,
    postal_code: Option<String>,
    hidden_location: Option<String>,
    source_profile_id: Option<String>,
    canonical_id: Option<String>,
    phone_display: Option<String>,
    published_at: Option<String>,
    traits_json: String,
    services_json: String,
    opening_times_json: String,
    media: Vec<MediaReference>,
}

pub(crate) fn search(
    core: &LadiesCore,
    request: SearchRequest,
    control: Option<&RequestControl>,
) -> Result<SearchResult, CoreError> {
    core.diagnostics.event(
        "SEARCH",
        format!(
            "Search requested city={} radius={} category={}",
            request.city, request.radius_km, request.category
        ),
    );
    filter::validate_request(&request)?;
    if let Some(control) = control {
        control.check()?;
    }
    let fetch_started = Instant::now();
    let downloaded =
        network::fetch_search(&core.source_session.0, &request, control).map_err(|error| {
            core.diagnostics
                .event("SEARCH", format!("Search fetch failed: {error}"));
            error
        })?;
    core.diagnostics
        .phase("SEARCH", "source_fetch_and_pagination", fetch_started);
    if let Some(control) = control {
        control.check()?;
    }
    let storage_started = Instant::now();
    let saved = storage::save_search_with_control(core, &request, downloaded, control);
    core.diagnostics
        .phase("STORAGE", "search_sqlite_write", storage_started);
    match &saved {
        Ok(response) => core.diagnostics.event(
            "STORAGE",
            format!(
                "Search saved run={} cards={}",
                response.run.search_run_id,
                response.profiles.len()
            ),
        ),
        Err(error) => core
            .diagnostics
            .event("STORAGE", format!("Search save failed: {error}")),
    }
    saved
}

pub(crate) fn load_profile(
    core: &LadiesCore,
    listing_id: i64,
    control: &RequestControl,
) -> Result<(), CoreError> {
    control.check()?;
    core.diagnostics
        .event("PROFILE", format!("Profile requested listing={listing_id}"));
    let target = storage::listing_target(core, listing_id, false)?;
    let network_started = Instant::now();
    let observation =
        core.source_session
            .0
            .get_profile(&target.url, &target.advert_id, Some(control))?;
    let (html, verified) = match observation {
        network::ProfileObservation::Active(html) => (html, true),
        network::ProfileObservation::Unverified(html) => (html, false),
        network::ProfileObservation::Unavailable(code) => {
            storage::save_status(core, &target, "UNAVAILABLE", code, false, Some(control))?;
            return Err(CoreError::Source(format!("Profile HTTP status {code}")));
        }
    };
    core.diagnostics
        .phase("HTTP", "profile_fetch", network_started);
    let fallback = Card {
        advert_id: target.advert_id.clone(),
        name: target.name.clone(),
        city: target.city.clone(),
        category: target.category.clone(),
        profile_url: target.url.clone(),
        thumbnail_url: None,
        has_video: false,
        is_premium: false,
        has_ai_content: false,
        has_18plus: false,
        has_stars: false,
    };
    let parse_started = Instant::now();
    let profile = match parse::parse_profile(&html, &fallback) {
        Ok(profile) => profile,
        Err(error) => {
            core.diagnostics.html("profile_parse_failed", &html);
            core.diagnostics.event(
                "PROFILE",
                format!("Profile parse failed listing={listing_id}: {error}"),
            );
            // Parsing failure does not negate confirmed availability; revalidate at commit.
            if verified {
                storage::save_status(core, &target, "ACTIVE", 200, false, Some(control))?;
            }
            return Err(error);
        }
    };
    core.diagnostics
        .phase("PROFILE", "html_parse", parse_started);
    core.diagnostics.event(
        "PROFILE",
        format!(
            "Profile parsed listing={} name={} media={} services_bytes={}",
            listing_id,
            profile.name,
            profile.media.len(),
            profile.services_json.len()
        ),
    );
    control.check()?;
    let storage_started = Instant::now();
    let result = storage::save_observed_profile(core, &target, profile, verified, Some(control));
    core.diagnostics
        .phase("STORAGE", "profile_sqlite_write", storage_started);
    match &result {
        Ok(saved) => core.diagnostics.event(
            "STORAGE",
            format!(
                "Profile saved listing={} snapshot={} new_snapshot={}",
                listing_id, saved.snapshot_id, saved.new_snapshot
            ),
        ),
        Err(error) => core
            .diagnostics
            .event("STORAGE", format!("Profile save failed: {error}")),
    }
    result.map(|_| ())
}

pub(crate) fn saved_status_targets(core: &LadiesCore) -> Result<Vec<i64>, CoreError> {
    storage::saved_status_targets(core)
}

pub(crate) fn check_saved_status(
    core: &LadiesCore,
    listing_id: i64,
    control: &RequestControl,
) -> Result<String, CoreError> {
    control.check()?;
    let target = storage::listing_target(core, listing_id, true)?;
    let observation =
        core.source_session
            .0
            .get_profile(&target.url, &target.advert_id, Some(control))?;
    let (status, http_status) = match observation {
        network::ProfileObservation::Active(_) => ("ACTIVE", 200),
        network::ProfileObservation::Unavailable(code) => ("UNAVAILABLE", code),
        network::ProfileObservation::Unverified(_) => {
            return Err(CoreError::Source(
                "Profile status: advert ID not verified".into(),
            ));
        }
    };
    storage::save_status(core, &target, status, http_status, true, Some(control))?;
    core.diagnostics.event(
        "PROFILE",
        format!("Status checked listing={listing_id} status={status} HTTP={http_status}"),
    );
    Ok(status.into())
}

#[cfg(test)]
impl SearchRequest {
    pub(crate) fn for_test() -> Self {
        Self {
            city: "Leipzig".into(),
            radius_km: 20,
            category: "".into(),
            age_min: 18,
            age_max: 60,
            height_min: 140,
            height_max: 200,
            filters_json: "{}".into(),
        }
    }
}

#[derive(Debug, Clone, uniffi::Record)]
pub struct ProfileIdentity {
    pub person_id: i64,
    pub status: String,
    pub profile_url: Option<String>,
    pub person_new: bool,
    pub listing_new: bool,
    pub has_video: bool,
    pub age: Option<String>,
}

/// Only explicit, unambiguous source traits from an existing snapshot.
pub(crate) fn known_age(traits_json: Option<&str>) -> Option<String> {
    let value: serde_json::Value = serde_json::from_str(traits_json?).ok()?;
    let mut ages = value
        .as_object()?
        .iter()
        .filter(|(key, _)| key.eq_ignore_ascii_case("Alter"));
    let (_, age) = ages.next()?;
    if ages.next().is_some() {
        return None;
    }
    let text = match age {
        serde_json::Value::String(text) => text.as_str(),
        serde_json::Value::Array(values) if values.len() == 1 => values[0].as_str()?,
        _ => return None,
    };
    let text = text.trim();
    let digits = text.get(..2)?;
    if !digits.bytes().all(|byte| byte.is_ascii_digit()) {
        return None;
    }
    let unit = text.get(2..)?.trim();
    if !unit.is_empty() && !matches!(unit.to_ascii_lowercase().as_str(), "jahr" | "jahre") {
        return None;
    }
    Some(digits.to_owned())
}

pub(crate) fn validated_profile_url(value: &str) -> Option<String> {
    parse::valid_profile_url(value)
}

pub(crate) fn profile_identity(
    core: &LadiesCore,
    listing_id: i64,
) -> Result<ProfileIdentity, CoreError> {
    let db = core.connection()?;
    profile_identity_from(&db, listing_id)
}

pub(crate) fn profile_identity_from(
    db: &rusqlite::Connection,
    listing_id: i64,
) -> Result<ProfileIdentity, CoreError> {
    let (person_id, status, url, person_new, listing_new, has_video, traits_json): (
        i64,
        String,
        Option<String>,
        bool,
        bool,
        bool,
        Option<String>,
    ) = db.query_row(
        "SELECT l.person_id,l.current_status,l.current_url,
                COALESCE(unixepoch('now')-unixepoch(p.first_seen_at) BETWEEN 0 AND 129599,0),
                COALESCE(unixepoch('now')-COALESCE(unixepoch(s.published_at),
                    unixepoch(l.published_at),unixepoch(l.first_seen_at)) BETWEEN 0 AND 129599,0),
                CASE WHEN l.current_snapshot_id IS NOT NULL THEN EXISTS(
                    SELECT 1 FROM snapshot_media m WHERE m.snapshot_id=l.current_snapshot_id
                    AND m.kind='VIDEO')
                ELSE COALESCE((SELECT r.has_video FROM search_results r
                    WHERE r.listing_id=l.listing_id
                    ORDER BY r.observed_at DESC,r.search_result_id DESC LIMIT 1),0) END,
                s.traits_json
         FROM listings l JOIN persons p ON p.person_id=l.person_id
         LEFT JOIN listing_snapshots s ON s.snapshot_id=l.current_snapshot_id
         WHERE l.listing_id=?1",
        [listing_id],
        |r| {
            Ok((
                r.get(0)?,
                r.get(1)?,
                r.get(2)?,
                r.get(3)?,
                r.get(4)?,
                r.get(5)?,
                r.get(6)?,
            ))
        },
    )?;
    Ok(ProfileIdentity {
        person_id,
        status: match status.as_str() {
            "ACTIVE" | "INACTIVE" | "UNAVAILABLE" => status,
            _ => "UNKNOWN".into(),
        },
        profile_url: url.and_then(|value| parse::valid_profile_url(&value)),
        person_new,
        listing_new,
        has_video,
        age: known_age(traits_json.as_deref()),
    })
}

#[cfg(test)]
mod profile_identity_tests {
    use super::*;

    #[test]
    fn identity_uses_listing_owner_and_only_persisted_status_and_media() {
        let core = LadiesCore::new(":memory:".into()).unwrap();
        let person = core.create_person(Some("Fixture".into())).unwrap();
        let listing = core
            .add_listing(person, None, "LADIES".into(), "42".into(), None)
            .unwrap();
        let value = profile_identity(&core, listing).unwrap();
        assert_eq!(value.person_id, person);
        assert_eq!(value.status, "UNKNOWN");
        assert!(value.person_new && value.listing_new);
        assert!(!value.has_video);
        assert!(value.age.is_none());
        assert!(value.profile_url.is_none());
        {
            let db = core.connection().unwrap();
            db.execute(
                "UPDATE listings SET current_status='ACTIVE',
                 current_url='https://m.ladies.de/sex-anzeigen/42' WHERE listing_id=?1",
                [listing],
            )
            .unwrap();
            db.execute(
                "UPDATE persons SET first_seen_at='2000-01-01' WHERE person_id=?1",
                [person],
            )
            .unwrap();
        }
        let value = profile_identity(&core, listing).unwrap();
        assert_eq!(value.status, "ACTIVE");
        assert!(!value.person_new);
        assert_eq!(
            value.profile_url.as_deref(),
            Some("https://www.ladies.de/sex-anzeigen/42")
        );
    }

    #[test]
    fn listing_new_uses_snapshot_publication_and_not_first_local_sighting() {
        let core = LadiesCore::new(":memory:".into()).unwrap();
        let person = core.create_person(None).unwrap();
        let listing = core
            .add_listing(person, None, "LADIES".into(), "43".into(), None)
            .unwrap();
        {
            let db = core.connection().unwrap();
            db.execute(
                "INSERT INTO listing_snapshots (listing_id,fingerprint,published_at)
                 VALUES (?1,'fixture','2000-01-01T00:00:00Z')",
                [listing],
            )
            .unwrap();
            let snapshot = db.last_insert_rowid();
            db.execute(
                "UPDATE listings SET current_snapshot_id=?1 WHERE listing_id=?2",
                rusqlite::params![snapshot, listing],
            )
            .unwrap();
        }
        assert!(!profile_identity(&core, listing).unwrap().listing_new);
        {
            let db = core.connection().unwrap();
            db.execute(
                "UPDATE listing_snapshots SET published_at=datetime('now','+1 day')
                 WHERE listing_id=?1",
                [listing],
            )
            .unwrap();
        }
        assert!(!profile_identity(&core, listing).unwrap().listing_new);
        {
            let db = core.connection().unwrap();
            db.execute(
                "UPDATE listing_snapshots SET published_at=datetime('now','-36 hours')
                 WHERE listing_id=?1",
                [listing],
            )
            .unwrap();
        }
        assert!(!profile_identity(&core, listing).unwrap().listing_new);
        {
            let db = core.connection().unwrap();
            db.execute(
                "UPDATE listings SET first_seen_at='2000-01-01' WHERE listing_id=?1",
                [listing],
            )
            .unwrap();
            db.execute(
                "UPDATE listing_snapshots SET published_at=datetime('now','-1 hour')
                 WHERE listing_id=?1",
                [listing],
            )
            .unwrap();
        }
        assert!(profile_identity(&core, listing).unwrap().listing_new);
    }

    struct SessionMock {
        pages: std::collections::HashMap<String, (u16, String)>,
        cancel_on_url: Option<(String, Arc<RequestControl>)>,
    }

    impl SessionMock {
        fn new() -> Self {
            let mut pages = std::collections::HashMap::new();
            pages.insert(
                "https://www.ladies.de/api/location?searchString=Leipzig&searchAddAlleRegionen=false"
                    .to_owned(),
                (200, r#"{"results":[{"slug":"leipzig","name":"Leipzig"}]}"#.to_owned()),
            );
            Self {
                pages,
                cancel_on_url: None,
            }
        }

        fn with_page(mut self, url: String, status: u16, body: String) -> Self {
            self.pages.insert(url, (status, body));
            self
        }

        fn cancel_during(mut self, url: String, control: Arc<RequestControl>) -> Self {
            self.cancel_on_url = Some((url, control));
            self
        }
    }

    impl network::Transport for SessionMock {
        fn get(&self, url: &str) -> Result<network::Response, CoreError> {
            if let Some((target, control)) = &self.cancel_on_url
                && target == url
            {
                control.cancel();
            }
            let (status, body) = self
                .pages
                .get(url)
                .unwrap_or_else(|| panic!("Unexpected URL {url}"));
            Ok(network::Response {
                status: *status,
                body: body.clone(),
                same_path: true,
            })
        }
    }

    fn test_card(id: u32) -> String {
        format!(
            "<div class='ladies-card'><a class='card-link' data-ref-id='{id}' href='/sex-anzeigen/huren-hostessen/{id}'></a><span class='card-name'>Name {id}</span><span class='card-city'>Leipzig</span></div>"
        )
    }

    fn test_html_page(total_pages: u32, advert_count: u32, ids: &[u32]) -> String {
        let cards: String = ids.iter().map(|id| test_card(*id)).collect();
        format!(
            "<html><script>totalPages: Number.parseInt(replaceWithDefault(\"{total_pages}\", 1)), advertCount: Number.parseInt(replaceWithDefault(\"{advert_count}\", 1)), distanceSearched: Number.parseInt(replaceWithDefault(\"20\", 1))</script>{cards}</html>"
        )
    }

    fn test_api_page(page: u32, total_pages: u32, advert_count: u32, ids: &[u32]) -> String {
        let cards: String = ids.iter().map(|id| test_card(*id)).collect();
        serde_json::json!({
            "pagination": {"currentPage": page, "totalPages": total_pages},
            "advertCount": advert_count,
            "distanceSearched": 20,
            "content": cards,
        })
        .to_string()
    }

    fn search_positions(core: &LadiesCore, run_id: i64) -> Vec<(String, i64)> {
        let db = core.connection().unwrap();
        let mut stmt = db
            .prepare(
                "SELECT l.external_listing_id, r.position
                 FROM search_results r
                 JOIN listings l ON l.listing_id=r.listing_id
                 WHERE r.search_run_id=?1
                 ORDER BY r.position",
            )
            .unwrap();
        stmt.query_map([run_id], |row| Ok((row.get(0)?, row.get(1)?)))
            .unwrap()
            .collect::<rusqlite::Result<Vec<_>>>()
            .unwrap()
    }

    fn run_finished_at(core: &LadiesCore, run_id: i64) -> Option<String> {
        core.connection()
            .unwrap()
            .query_row(
                "SELECT finished_at FROM search_runs WHERE search_run_id=?1",
                [run_id],
                |row| row.get(0),
            )
            .unwrap()
    }

    #[test]
    fn search_session_streams_three_pages_preserving_page_one_positions() {
        let core = LadiesCore::new(":memory:".into()).unwrap();
        let query = SearchRequest::for_test();
        let mock = SessionMock::new()
            .with_page(
                network::search_url("leipzig", 20, 1, "", false),
                200,
                test_html_page(3, 6, &[101, 102]),
            )
            .with_page(
                network::search_url("leipzig", 20, 2, "", true),
                200,
                test_api_page(2, 3, 6, &[101, 103, 104]),
            )
            .with_page(
                network::search_url("leipzig", 20, 3, "", true),
                200,
                test_api_page(3, 3, 6, &[105, 106]),
            );
        let session = start_search_session(
            &core,
            query,
            crate::saved_search::LocalVisibility::default(),
            None,
        );
        let control = Arc::new(RequestControl::default());

        let step1 = session
            .fetch_first_page_with_transport(&mock, &control)
            .unwrap();
        let run_id = step1.response.search_run_id;
        assert_eq!(
            (step1.current_page, step1.total_pages, step1.has_more),
            (1, 3, true)
        );
        assert!(!step1.response.partial);
        assert!(step1.response.radius_verified);
        assert!(run_finished_at(&core, run_id).is_none());
        assert_eq!(
            search_positions(&core, run_id),
            vec![("101".into(), 1), ("102".into(), 2)]
        );

        let step2 = session
            .fetch_next_page_with_transport(&mock, &control)
            .unwrap();
        assert_eq!(
            (step2.current_page, step2.total_pages, step2.has_more),
            (2, 3, true)
        );
        assert!(run_finished_at(&core, run_id).is_none());
        assert_eq!(
            search_positions(&core, run_id),
            vec![
                ("101".into(), 1),
                ("102".into(), 2),
                ("103".into(), 3),
                ("104".into(), 4)
            ]
        );

        let step3 = session
            .fetch_next_page_with_transport(&mock, &control)
            .unwrap();
        assert_eq!(
            (step3.current_page, step3.total_pages, step3.has_more),
            (3, 3, false)
        );
        assert!(!step3.response.partial);
        assert!(step3.response.radius_verified);
        assert!(run_finished_at(&core, run_id).is_some());
        assert_eq!(
            search_positions(&core, run_id),
            vec![
                ("101".into(), 1),
                ("102".into(), 2),
                ("103".into(), 3),
                ("104".into(), 4),
                ("105".into(), 5),
                ("106".into(), 6)
            ]
        );
    }

    #[test]
    fn search_session_finish_partial_keeps_loaded_pages_without_removing_saved_results() {
        let core = LadiesCore::new(":memory:".into()).unwrap();
        let query = SearchRequest::for_test();
        let saved_id = crate::saved_search::save_with_local(
            &core,
            "Leipzig Test".into(),
            query.clone(),
            crate::saved_search::LocalVisibility::default(),
        )
        .unwrap();
        let control = Arc::new(RequestControl::default());

        let baseline_mock = SessionMock::new().with_page(
            network::search_url("leipzig", 20, 1, "", false),
            200,
            test_html_page(1, 3, &[101, 102, 103]),
        );
        let baseline = start_search_session(
            &core,
            query.clone(),
            crate::saved_search::LocalVisibility::default(),
            Some(saved_id.clone()),
        );
        let base_step = baseline
            .fetch_first_page_with_transport(&baseline_mock, &control)
            .unwrap();
        assert!(!base_step.has_more);
        assert!(!base_step.response.partial);

        // Page 3 is intentionally absent: finish_partial must stop after page 2.
        let partial_mock = SessionMock::new()
            .with_page(
                network::search_url("leipzig", 20, 1, "", false),
                200,
                test_html_page(3, 6, &[101, 102]),
            )
            .with_page(
                network::search_url("leipzig", 20, 2, "", true),
                200,
                test_api_page(2, 3, 6, &[104, 105]),
            );
        let session = start_search_session(
            &core,
            query,
            crate::saved_search::LocalVisibility::default(),
            Some(saved_id.clone()),
        );
        assert!(
            session
                .fetch_first_page_with_transport(&partial_mock, &control)
                .unwrap()
                .has_more
        );
        let step2 = session
            .fetch_next_page_with_transport(&partial_mock, &control)
            .unwrap();
        assert_eq!(
            (step2.current_page, step2.total_pages, step2.has_more),
            (2, 3, true)
        );

        let finalized = session.finish_partial().unwrap();
        assert!(finalized.response.partial);
        assert!(!finalized.has_more);
        assert_eq!((finalized.current_page, finalized.total_pages), (2, 3));
        assert!(run_finished_at(&core, finalized.response.search_run_id).is_some());
        assert_eq!(
            search_positions(&core, finalized.response.search_run_id),
            vec![
                ("101".into(), 1),
                ("102".into(), 2),
                ("104".into(), 3),
                ("105".into(), 4)
            ]
        );

        let db = core.connection().unwrap();
        let present: Vec<String> = {
            let mut stmt = db
                .prepare(
                    "SELECT result_key FROM saved_search_results
                     WHERE saved_search_id=?1 AND present=1 ORDER BY position",
                )
                .unwrap();
            stmt.query_map([&saved_id], |row| row.get(0))
                .unwrap()
                .collect::<rusqlite::Result<Vec<_>>>()
                .unwrap()
        };
        assert_eq!(present, vec!["101", "102", "103"]);
        let (last_attempt, last_error): (Option<String>, Option<String>) = db
            .query_row(
                "SELECT last_attempt_at, last_error FROM saved_searches WHERE saved_search_id=?1",
                [&saved_id],
                |row| Ok((row.get(0)?, row.get(1)?)),
            )
            .unwrap();
        assert!(last_attempt.is_some());
        assert!(last_error.is_some());
    }

    #[test]
    fn search_session_first_page_error_or_cancel_leaves_previous_run_untouched() {
        let core = LadiesCore::new(":memory:".into()).unwrap();
        let query = SearchRequest::for_test();
        let ok_mock = SessionMock::new().with_page(
            network::search_url("leipzig", 20, 1, "", false),
            200,
            test_html_page(1, 2, &[101, 102]),
        );
        let control = Arc::new(RequestControl::default());
        let first_session = start_search_session(
            &core,
            query.clone(),
            crate::saved_search::LocalVisibility::default(),
            None,
        );
        let run1 = first_session
            .fetch_first_page_with_transport(&ok_mock, &control)
            .unwrap()
            .response
            .search_run_id;

        let failing_mock = SessionMock::new().with_page(
            network::search_url("leipzig", 20, 1, "", false),
            500,
            "error".into(),
        );
        let failed = start_search_session(
            &core,
            query.clone(),
            crate::saved_search::LocalVisibility::default(),
            None,
        );
        assert!(
            failed
                .fetch_first_page_with_transport(&failing_mock, &control)
                .is_err()
        );
        assert!(failed.finish_partial().is_err());

        let cancel_control = Arc::new(RequestControl::default());
        let cancel_mock = SessionMock::new()
            .with_page(
                network::search_url("leipzig", 20, 1, "", false),
                200,
                test_html_page(1, 2, &[201, 202]),
            )
            .cancel_during(
                network::search_url("leipzig", 20, 1, "", false),
                Arc::clone(&cancel_control),
            );
        let cancelled = start_search_session(
            &core,
            query,
            crate::saved_search::LocalVisibility::default(),
            None,
        );
        assert!(matches!(
            cancelled.fetch_first_page_with_transport(&cancel_mock, &cancel_control),
            Err(CoreError::Source(reason)) if reason == "Operation cancelled"
        ));
        assert!(cancelled.finish_partial().is_err());

        let run_count: i64 = core
            .connection()
            .unwrap()
            .query_row("SELECT COUNT(*) FROM search_runs", [], |row| row.get(0))
            .unwrap();
        assert_eq!(run_count, 1);
        assert_eq!(
            search_positions(&core, run1),
            vec![("101".into(), 1), ("102".into(), 2)]
        );
    }
}
