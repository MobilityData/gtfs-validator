# Desktop installer tests

The [Package Installers](../.github/workflows/package_installers.yml) workflow tests every desktop
installer it builds before it is published, on pull requests, on pushes to `master` and on
releases. The installers ship their own trimmed Java runtime, so they can fail where the CLI and
the unit tests pass, for example when a JDK module or a `ServiceLoader` service is missing from the
packaged app.

On pull requests, the installers are built from the branch's own commit, not from its merge with
`master`, so the results describe the branch as it is.

## Launch check

In the `build_push` job, right after the installers are built,
[`check_installers_launch.sh`](../.github/scripts/check_installers_launch.sh) installs each `.dmg`,
`.pkg`, `.deb` and `.msi`, starts the app and fails if it exits within 30 seconds or logs an
uncaught exception. It is a quick check that the app starts at all.

## UI test

The `ui_test` job (`UI test - <os>`) runs after `build_push`, downloads the `Installer - <os>`
artifact and uses the installed app the way a person would, with real mouse clicks, keystrokes and
screenshots.

| OS | Installers tested | How the app is opened |
| --- | --- | --- |
| macOS | `.dmg`, then `.pkg` (ZIP only, as it installs the same app) | `open -a "GTFS Validator"` |
| Windows | `.msi` | The Start menu shortcut |
| Ubuntu | `.deb` | The installed launcher, on an Xvfb virtual display |

For the `.dmg`, `.msi` and `.deb`, [`ui_test.py`](../.github/scripts/ui_test/ui_test.py) validates
`web/client/cypress/fixtures/sample-feed.zip` three ways, the input types the app accepts:

- the ZIP file;
- the feed extracted to a folder;
- an `http://127.0.0.1` URL served by the test itself, so the job does not depend on the external
  network. Downloading from a URL goes through the HTTP client, which needs JDK modules of its own,
  such as `jdk.net`.

Each validation:

1. Opens the app and waits for the `GTFS Input` and `Output Directory` labels.
2. Clicks the field under each label, replaces its text with the source and a new, empty output
   directory, and checks that each value is shown in its field.
3. Clicks **Validate** and checks that the validation starts, then waits up to 90 seconds for
   `report.json` and `report.html`.
4. Fails if the app shows its error dialog, if `report.html` or `report.json` is missing, if
   `system_errors.json` lists any error, if the report is for a different source than the one
   typed, or if the app log has `Error running validation` or an uncaught exception.
5. Checks `report.json`: it has a validator version and the feed's files, counts agencies, routes,
   stops and trips, and has the same counts and notices for the ZIP, the folder and the URL, which
   hold the same feed.
6. Closes the app and the browser that opened the report.

Controls are found by reading the screen with OCR (Tesseract), using the labels a user sees, so
the same steps work with each OS's look and feel. A change to those labels in
`GtfsValidatorApp.properties` needs the same change in `ui_test.py`. A field that does not show its
new value, or a validation that does not start after the click, is tried once more before the test
fails.

On releases, a UI test failure is reported but does not fail the run. The installers are uploaded
to the release before the UI test runs, so it cannot stop a release, and a failed OCR read would
otherwise look like a broken release. Check the `UI test - <os>` jobs of the release run.

## Running it on demand

To test the installers of any branch without opening a pull request, start the Package Installers
workflow from the repository's **Actions** tab with **Run workflow** and pick the branch. It builds
the installers and runs the launch check and the UI test.

## Reading a failure

The job log has one group per input type (`zip`, `folder`, `url`) with the reason of each failure.
The `UI test - <os>` artifact, uploaded also when the job fails, has one folder per installer with:

- a screenshot of each step, numbered in order, and one at the moment of a failure;
- the app log of each validation, for example `url-run.log`.

## Running it locally

The test drives the real mouse and keyboard, so do not use the computer while it runs. Install the
app from an installer, install Tesseract (`brew install tesseract`, `choco install tesseract` or
`apt-get install tesseract-ocr`), then run from the repository root:

```
pip install -r .github/scripts/ui_test/requirements.txt
python .github/scripts/ui_test/ui_test.py --app "<app>" --feed web/client/cypress/fixtures/sample-feed.zip
```

`<app>` is `/Applications/GTFS Validator.app` on macOS, the `GTFS Validator` Start menu shortcut
(`.lnk`) on Windows and the `bin/GTFS Validator` launcher the `.deb` installs under `/opt` on Linux. On macOS, the terminal
needs the Accessibility and Screen Recording permissions. Screenshots are written to
`ui-test-screenshots`, or to the folder in the `UI_TEST_SCREENSHOTS` environment variable.
