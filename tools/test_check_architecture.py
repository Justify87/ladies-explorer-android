import unittest
import subprocess
import tempfile
from pathlib import Path
import sys

from check_architecture import (APP, BASE, VIDEO, PKG, LOCAL_OPTIONS, source_file, wiring,
                                tracked_paths, dependency_file, manifest_errors, native_errors,
                                backup_config_errors, CLOUD_DOMAINS, DEVICE_DOMAINS)

ANDROID_NS = "http://schemas.android.com/apk/res/android"
GOOD_APP = "RustImageNetworkClient(core::loadDisplayImage)\nNetworkFetcher.Factory(client)"
GOOD_VIDEO = ("\n".join(f'"{name}" to "{value}"' for name, value in LOCAL_OPTIONS.items())
              + '\nplayer.setOptionString(name, value)\napp.coreStore.loadDisplayVideo(url)\n'
              + 'player.command(arrayOf("loadfile", source.file.absolutePath, "replace"))')


def manifest(permissions=("android.permission.INTERNET",), allow_backup="false"):
    perms = "".join(f'<uses-permission android:name="{p}"/>' for p in permissions)
    return (f'<manifest xmlns:android="{ANDROID_NS}" package="{PKG}.debug">{perms}'
            f'<application android:allowBackup="{allow_backup}" android:dataExtractionRules="@xml/data_extraction_rules" android:fullBackupContent="@xml/backup_rules"/></manifest>')


def rules(errors):
    return sorted({e[0] for e in errors})


class SourceRulesTest(unittest.TestCase):
    def test_arc01_source_transport(self):
        ui = BASE + "ui/Example.kt"
        self.assertEqual(["ARC-01"], rules(source_file(ui, "import java.net.URL")))
        self.assertEqual([], source_file(ui, "val text = \"java.net.URL\""))

    def test_arc01_network_fetcher_only_in_application(self):
        ui = BASE + "ui/Example.kt"
        self.assertEqual(["ARC-01"], rules(source_file(ui, "NetworkFetcher . Factory (client)")))
        self.assertEqual([], source_file(APP, "NetworkFetcher.Factory(client)"))

    def test_arc02_database_api(self):
        ui = BASE + "ui/Example.kt"
        self.assertEqual(["ARC-02"], rules(source_file(ui, "import android.database.sqlite.SQLiteDatabase")))
        self.assertEqual([], source_file(ui, "val label = \"RoomDatabase\""))

    def test_arc04_generated_bindings(self):
        ui = BASE + "ui/Example.kt"
        self.assertEqual(["ARC-04"], rules(source_file(ui, "class LadiesCore {}")))
        self.assertEqual([], source_file(ui, "class Other {}"))

    def test_arc07_libmpv_only_in_gallery(self):
        ui = BASE + "ui/Example.kt"
        self.assertEqual(["ARC-07"], rules(source_file(ui, "import dev.jdtech.mpv.MPVLib")))
        self.assertEqual([], source_file(VIDEO, "import dev.jdtech.mpv.MPVLib"))

    def test_dependencies(self):
        self.assertEqual(["ARC-01"], rules(dependency_file("app/build.gradle.kts", 'implementation("io.ktor:ktor-client-core:3.0.0")')))
        self.assertEqual(["ARC-02"], rules(dependency_file("app/build.gradle.kts", 'implementation("androidx.room:room-runtime:2.6.0")')))
        self.assertEqual([], dependency_file("app/build.gradle.kts", 'implementation("io.coil-kt.coil3:coil-compose:3.0.0")'))


class WiringTest(unittest.TestCase):
    def test_good_wiring(self):
        self.assertEqual([], wiring(GOOD_APP, GOOD_VIDEO))

    def test_missing_coil_adapter(self):
        self.assertEqual(["ARC-01"], rules(wiring("", GOOD_VIDEO)))

    def test_player_options_must_be_exact(self):
        self.assertEqual(["ARC-07"], rules(wiring(GOOD_APP, GOOD_VIDEO + '\n"ytdl" to "yes"')))
        self.assertEqual(["ARC-07"], rules(wiring(GOOD_APP, GOOD_VIDEO.replace('"config" to "no"', ""))))


class TrackedPathsTest(unittest.TestCase):
    def test_private_and_vendored_paths(self):
        self.assertEqual(["ARC-08"], rules(tracked_paths(["fixtures/ladies-export-1.zip"])))
        self.assertEqual(["ARC-04"], rules(tracked_paths(["app/src/main/jniLibs/libladies_core.so"])))
        self.assertEqual([], tracked_paths(["tools/m05-reference.py", "app/src/test/resources/synthetic.png"]))


class ApkTest(unittest.TestCase):
    def test_manifest_allows_coarse_location_only(self):
        self.assertEqual([], manifest_errors(manifest(("android.permission.INTERNET", "android.permission.ACCESS_COARSE_LOCATION"))))
        self.assertEqual(["ARC-08"], rules(manifest_errors(manifest(("android.permission.INTERNET", "android.permission.ACCESS_FINE_LOCATION")))))
        self.assertEqual(["ARC-08"], rules(manifest_errors(manifest(("android.permission.INTERNET", "android.permission.ACCESS_BACKGROUND_LOCATION")))))
        framework = PKG + ".debug.DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION"
        self.assertEqual([], manifest_errors(manifest(("android.permission.INTERNET", framework))))
        self.assertEqual(["ARC-08"], rules(manifest_errors(manifest(("android.permission.INTERNET", PKG + ".DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION")))))

    def test_manifest_backup_and_internet(self):
        self.assertEqual(["ARC-08"], rules(manifest_errors(manifest(allow_backup="true"))))
        self.assertEqual(["ARC-08"], rules(manifest_errors(manifest(permissions=()))))

    def test_backup_rules_must_exclude_all_domains(self):
        ok = ('<data-extraction-rules><cloud-backup>' + "".join(f'<exclude domain="{d}" path="."/>' for d in CLOUD_DOMAINS)
              + '</cloud-backup><device-transfer>' + "".join(f'<exclude domain="{d}" path="."/>' for d in DEVICE_DOMAINS)
              + '</device-transfer></data-extraction-rules>')
        backup = ('<full-backup-content>' + "".join(f'<exclude domain="{d}" path="."/>' for d in CLOUD_DOMAINS)
                  + '</full-backup-content>')
        wired = 'android:dataExtractionRules="@xml/data_extraction_rules" android:fullBackupContent="@xml/backup_rules"'
        self.assertEqual([], backup_config_errors(wired, ok, backup))
        self.assertEqual(["ARC-08"], rules(backup_config_errors(wired, ok.replace('domain="device_file"', 'domain="x"'), backup)))
        self.assertEqual(["ARC-08"], rules(backup_config_errors(wired, ok, backup.replace('domain="root"', 'domain="x"'))))
        self.assertEqual(["ARC-08"], rules(backup_config_errors("", ok, backup)))

    def test_manifest_requires_backup_rule_attributes(self):
        bare = f'<manifest xmlns:android="{ANDROID_NS}" package="{PKG}.debug"><uses-permission android:name="android.permission.INTERNET"/><application android:allowBackup="false"/></manifest>'
        self.assertEqual(["ARC-08"], rules(manifest_errors(bare)))

    def test_native_bridge_required(self):
        self.assertEqual([], native_errors(["lib/arm64-v8a/libladies_core.so", "lib/arm64-v8a/libjnidispatch.so"]))
        self.assertEqual(["ARC-04"], rules(native_errors(["lib/arm64-v8a/libladies_core.so"])))


class RealRepositoryTest(unittest.TestCase):
    def run_script(self, files):
        script = Path(__file__).resolve().with_name("check_architecture.py")
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp)
            subprocess.run(["git", "init", "-q", str(root)], check=True, timeout=30)
            for path, content in files.items():
                file = root / path
                file.parent.mkdir(parents=True, exist_ok=True)
                file.write_text(content, encoding="utf-8")
            subprocess.run(["git", "add", "-A"], cwd=root, check=True, timeout=30)
            return subprocess.run([sys.executable, str(script), "--root", str(root)],
                                  capture_output=True, text=True, timeout=60).returncode

    def test_clean_tree_passes_and_violation_fails(self):
        clean = {APP: GOOD_APP, VIDEO: GOOD_VIDEO, BASE + "ui/Example.kt": "class Example",
                 "app/src/main/AndroidManifest.xml": '<application android:dataExtractionRules="@xml/data_extraction_rules" android:fullBackupContent="@xml/backup_rules"/>',
                 "app/src/main/res/xml/data_extraction_rules.xml": "".join(
                     [f'<data-extraction-rules><cloud-backup>']
                     + [f'<exclude domain="{d}" path="."/>' for d in CLOUD_DOMAINS]
                     + ['</cloud-backup><device-transfer>']
                     + [f'<exclude domain="{d}" path="."/>' for d in DEVICE_DOMAINS]
                     + ['</device-transfer></data-extraction-rules>']),
                 "app/src/main/res/xml/backup_rules.xml": "<full-backup-content>" + "".join(f'<exclude domain="{d}" path="."/>' for d in CLOUD_DOMAINS) + "</full-backup-content>"}
        self.assertEqual(0, self.run_script(clean))
        self.assertEqual(1, self.run_script({**clean, BASE + "ui/Example.kt": "import java.net.URL"}))


if __name__ == "__main__":
    unittest.main()
