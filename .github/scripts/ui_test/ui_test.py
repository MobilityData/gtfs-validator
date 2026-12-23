#!/usr/bin/env python3
"""Drives the installed GTFS Validator desktop app the way a user would.

The feed is validated three ways, the input types the app offers: the ZIP file, the feed
extracted to a folder, and a URL served by a local HTTP server, so no external network is needed.
For each one it opens the app, types the source and an output directory into the form, clicks
Validate and checks the report. Controls are found by reading the screen with OCR, using the
labels a user sees, so the same steps work with each OS's look and feel.

Usage: ui_test.py --app <what a user opens> --feed <GTFS zip> [--inputs zip,folder,url]
  --app is the .app bundle on macOS, the Start menu shortcut on Windows and the launcher on Linux.
"""

import argparse
import difflib
import functools
import http.server
import json
import os
import pathlib
import platform
import re
import shutil
import socketserver
import subprocess
import sys
import tempfile
import threading
import time
import zipfile

import pyautogui
import pytesseract
from PIL import Image, ImageGrab

SCREENSHOTS_DIR = pathlib.Path(
    os.environ.get("UI_TEST_SCREENSHOTS", "ui-test-screenshots")
)
# The app truncates this log each time it starts.
APP_LOG = pathlib.Path.home() / "GtfsValidator" / "run.log"
APP_LOG_ERRORS = re.compile(r"Error running validation|Uncaught application exception")
SYSTEM = platform.system()
IS_MAC = SYSTEM == "Darwin"
IS_WINDOWS = SYSTEM == "Windows"
APP_EXE = "GTFS Validator.exe"
# Matched exactly against the process name: matching the command line (pgrep -f) would also
# match this script, whose --app argument contains the launcher path.
APP_PROCESS = "GTFS Validator"
BROWSERS = {
    "Darwin": ["Safari"],
    "Windows": ["msedge.exe", "chrome.exe", "firefox.exe"],
    "Linux": ["firefox", "chrome"],
}
WINDOW_TIMEOUT_SECONDS = 60
# The sample feed validates in a few seconds.
VALIDATION_TIMEOUT_SECONDS = 90
VALIDATION_START_SECONDS = 15
QUIT_TIMEOUT_SECONDS = 10
APP_WINDOW_TITLE = "GTFS Schedule Validator"
# How close a word read back from a field must be to the typed value, from 0 to 1.
READ_BACK_SIMILARITY = 0.85
OCR_PIXELS_PER_POINT = 3

# The fail-safe stops pyautogui when the pointer is in a screen corner, which is where a CI
# desktop may leave it; no one is at the keyboard to need it.
pyautogui.FAILSAFE = False

_step = 0


class UiTestFailure(Exception):
    pass


class Screen:
    """A screenshot and the words OCR read on it."""

    def __init__(self, image, region=None):
        """Reads `image`, or only `region` of it, a (left, top, right, bottom) in points."""
        self.image = image
        # Screenshots are in pixels and clicks in points (2 pixels per point on Retina).
        # Tesseract misreads the app's small text at 1 pixel per point, so the image is
        # enlarged to OCR_PIXELS_PER_POINT first.
        scale = image.width / pyautogui.size().width
        origin = (0, 0)
        if region:
            origin = region[:2]
            image = image.crop(tuple(round(v * scale) for v in region))
        image = image.convert("RGB")
        if scale < OCR_PIXELS_PER_POINT:
            factor = OCR_PIXELS_PER_POINT / scale
            image = image.resize(
                (round(image.width * factor), round(image.height * factor)),
                Image.LANCZOS,
            )
            scale = OCR_PIXELS_PER_POINT
        # Each mode misses some labels the other reads (grayscale reads the Windows buttons,
        # color the Linux labels), so both are read and their lines kept.
        self.lines = []
        for variant in (image, image.convert("L")):
            data = pytesseract.image_to_data(
                variant, output_type=pytesseract.Output.DICT
            )
            lines = {}
            for i, text in enumerate(data["text"]):
                word = _normalize(text)
                if word:
                    key = (
                        data["block_num"][i],
                        data["par_num"][i],
                        data["line_num"][i],
                    )
                    box = (
                        origin[0] + data["left"][i] / scale,
                        origin[1] + data["top"][i] / scale,
                        origin[0] + (data["left"][i] + data["width"][i]) / scale,
                        origin[1] + (data["top"][i] + data["height"][i]) / scale,
                    )
                    lines.setdefault(key, []).append((word, box))
            self.lines.extend(lines.values())

    def find(self, phrase, not_after=None, below_right_of=None):
        """Returns the (left, top, right, bottom) box of `phrase` in screen points, or None.

        A match right after the word `not_after` is skipped, so the label "Output Directory:"
        is not mistaken for the "Choose Output Directory..." button. Lines are not required to
        hold only the phrase: OCR can merge text from windows behind the app into them.
        With `below_right_of` (x, y), only matches right of x and below y count.
        """
        tokens = [_normalize(t) for t in phrase.split()]
        for words in self.lines:
            for start in range(len(words) - len(tokens) + 1):
                if not_after and start > 0 and words[start - 1][0] == not_after:
                    continue
                match = words[start : start + len(tokens)]
                if [word for word, _ in match] == tokens:
                    boxes = [box for _, box in match]
                    if below_right_of and (
                        min(b[0] for b in boxes) < below_right_of[0]
                        or min(b[1] for b in boxes) <= below_right_of[1]
                    ):
                        continue
                    return (
                        min(b[0] for b in boxes),
                        min(b[1] for b in boxes),
                        max(b[2] for b in boxes),
                        max(b[3] for b in boxes),
                    )
        return None

    def contains(self, text):
        """Whether `text`, or something close to it, is part of a word on screen.

        OCR reads a path as one or a few words and can drop a hyphen or a letter, so hyphens
        are ignored and a READ_BACK_SIMILARITY match is enough.
        """
        needle = _normalize(text).replace("-", "")
        for words in self.lines:
            for word, _ in words:
                word = word.replace("-", "")
                if needle in word:
                    return True
                for start in range(max(1, len(word) - len(needle) + 1)):
                    part = word[start : start + len(needle)]
                    ratio = difflib.SequenceMatcher(None, needle, part).ratio()
                    if ratio >= READ_BACK_SIMILARITY:
                        return True
        return False


def _normalize(word):
    # Trailing dots are dropped so "File..." matches "File"; inner ones stay for file names.
    return re.sub(r"[^a-z0-9.\-]", "", word.lower()).rstrip(".")


def grab_screen():
    # pyautogui's screenshot needs gnome-screenshot on Linux; Pillow reads the X display directly.
    return ImageGrab.grab()


def save_screenshot(image, name):
    global _step
    _step += 1
    SCREENSHOTS_DIR.mkdir(parents=True, exist_ok=True)
    image.save(SCREENSHOTS_DIR / f"{_step:02d}-{name}.png")


def app_window_region():
    """The app window's (left, top, right, bottom) on Windows, or None.

    On Windows the runner's console windows sit behind the app, and OCR mixes their text into
    the form's lines, so only the window is read there.
    """
    if not IS_WINDOWS:
        return None
    import pygetwindow

    for window in pygetwindow.getWindowsWithTitle(APP_WINDOW_TITLE):
        if window.title == APP_WINDOW_TITLE and window.width > 0:
            return (window.left, window.top, window.right, window.bottom)
    return None


def read_screen(name=None, app_window=False):
    """Takes a screenshot, saved under `name` when given, and reads it.

    With `app_window`, only the app window is read where app_window_region finds it.
    """
    image = grab_screen()
    if name:
        save_screenshot(image, name)
    return Screen(image, app_window_region() if app_window else None)


def wait_for_text(phrases, timeout, name):
    """Waits until every phrase is on screen; returns their boxes."""
    deadline = time.monotonic() + timeout
    while True:
        screen = read_screen(app_window=True)
        boxes = {p: screen.find(p, not_after="choose") for p in phrases}
        if all(boxes.values()):
            save_screenshot(screen.image, name)
            return boxes
        if time.monotonic() > deadline:
            read_screen(f"{name}-timeout")
            missing = [p for p, box in boxes.items() if not box]
            raise UiTestFailure(f"{missing} not on screen after {timeout}s")
        time.sleep(2)


def center(box):
    return ((box[0] + box[2]) / 2, (box[1] + box[3]) / 2)


def fill_field_between(label_box, button_box, text):
    """Fills the text field the app lays out between a section label and its chooser button."""
    x = center(button_box)[0]
    y = (label_box[3] + button_box[1]) / 2
    pyautogui.click(x, y)
    pyautogui.hotkey("command" if IS_MAC else "ctrl", "a")
    pyautogui.write(text, interval=0.02)


def fill_and_check(boxes, label_text, button_text, text, expected, name):
    """Fills a field, then checks `expected` is on screen; tries once more before failing.

    `expected` is a part of `text` that OCR reliably reads back as one piece.
    """
    for attempt in (1, 2):
        fill_field_between(boxes[label_text], boxes[button_text], text)
        if read_screen(f"{name}-{attempt}", app_window=True).contains(expected):
            return
        print(
            f"'{expected}' not read back from the {label_text} field (attempt {attempt})"
        )
    raise UiTestFailure(
        f"'{expected}' is not in the {label_text} field, a dialog may be covering the form"
    )


def launch_app(app):
    if IS_MAC:
        subprocess.run(["open", "-a", app], check=True)
    elif IS_WINDOWS:
        os.startfile(app)
    else:
        subprocess.Popen(
            [app],
            stdout=subprocess.DEVNULL,
            stderr=subprocess.DEVNULL,
            start_new_session=True,
        )


def app_running():
    if IS_WINDOWS:
        tasks = subprocess.run(
            ["tasklist", "/FI", f"IMAGENAME eq {APP_EXE}", "/NH"],
            capture_output=True,
            text=True,
        ).stdout
        return APP_EXE.lower() in tasks.lower()
    return (
        subprocess.run(["pgrep", "-x", APP_PROCESS], capture_output=True).returncode
        == 0
    )


def kill_app():
    if IS_WINDOWS:
        subprocess.run(["taskkill", "/F", "/IM", APP_EXE], capture_output=True)
    else:
        subprocess.run(["pkill", "-9", "-x", APP_PROCESS], check=False)


def quit_apps():
    if IS_MAC:
        for name in ["GTFS Validator"] + BROWSERS[SYSTEM]:
            subprocess.run(["osascript", "-e", f'quit app "{name}"'], check=False)
    elif IS_WINDOWS:
        subprocess.run(["taskkill", "/IM", APP_EXE], capture_output=True)
        for browser in BROWSERS[SYSTEM]:
            subprocess.run(["taskkill", "/F", "/IM", browser], capture_output=True)
    else:
        subprocess.run(["pkill", "-x", APP_PROCESS], check=False)
        for browser in BROWSERS[SYSTEM]:
            subprocess.run(["pkill", "-f", browser], check=False)
    deadline = time.monotonic() + QUIT_TIMEOUT_SECONDS
    while app_running() and time.monotonic() < deadline:
        time.sleep(1)
    if app_running():
        print(f"The app did not quit within {QUIT_TIMEOUT_SECONDS}s, killing it")
        kill_app()
        time.sleep(2)


def check_system_errors(output_dir):
    system_errors = output_dir / "system_errors.json"
    if not system_errors.exists():
        raise UiTestFailure(f"system_errors.json not written to {output_dir}")
    notices = json.loads(system_errors.read_text()).get("notices", [])
    if notices:
        codes = sorted({n.get("code", "?") for n in notices})
        raise UiTestFailure(f"the validation reported system errors: {codes}")


def load_report(output_dir):
    """Returns report.json, waiting briefly in case the app is still writing it."""
    deadline = time.monotonic() + 10
    while True:
        try:
            return json.loads((output_dir / "report.json").read_text())
        except json.JSONDecodeError:
            if time.monotonic() > deadline:
                raise UiTestFailure("report.json is not valid JSON")
            time.sleep(0.5)


def check_report(report):
    """Fails if the report does not describe a loaded feed; returns what all inputs must share.

    The ZIP, the folder and the URL hold the same feed, so their counts and notices must match.
    """
    summary = report.get("summary", {})
    counts = summary.get("counts") or {}
    if not summary.get("validatorVersion"):
        raise UiTestFailure("report.json has no validator version")
    if not summary.get("files"):
        raise UiTestFailure("report.json lists no feed files")
    empty = [c for c in ("Agencies", "Routes", "Stops", "Trips") if not counts.get(c)]
    if empty:
        raise UiTestFailure(f"report.json counts no {', '.join(empty)}: {counts}")
    notices = sorted(
        (n.get("code"), n.get("totalNotices")) for n in report.get("notices", [])
    )
    return {"counts": counts, "notices": notices}


def check_validated_source(output_dir, source):
    """Fails if the report is for another source, e.g. the one the app restored at startup."""
    summary = load_report(output_dir).get("summary", {})
    # A folder is reported as a URI with a trailing separator.
    validated = (summary.get("gtfsInput") or "").rstrip("/\\")
    is_url = re.compile(r"https?://")
    if bool(is_url.match(validated)) != bool(
        is_url.match(source)
    ) or not validated.endswith(re.split(r"[/\\]", source)[-1]):
        raise UiTestFailure(f"the report is for '{validated}', not for '{source}'")


def app_log_error():
    """The first error line in the app log, or None."""
    if APP_LOG.exists():
        for line in APP_LOG.read_text(errors="replace").splitlines():
            if APP_LOG_ERRORS.search(line):
                return line.strip()
    return None


def check_app_log():
    error = app_log_error()
    if error:
        raise UiTestFailure(f"the app logged: {error}")


def validate(app, source, label):
    output_dir = pathlib.Path(tempfile.mkdtemp(prefix=f"ui-test-{label}-"))

    launch_app(app)
    boxes = wait_for_text(
        [
            "GTFS Input",
            "Choose Local File",
            "Output Directory",
            "Choose Output Directory",
        ],
        WINDOW_TIMEOUT_SECONDS,
        f"{label}-window",
    )

    # OCR splits a URL around its dots, so only the name without its extension is checked.
    source_name = re.sub(r"\.zip$", "", re.split(r"[/\\]", source)[-1])
    fill_and_check(
        boxes,
        "GTFS Input",
        "Choose Local File",
        source,
        source_name,
        f"{label}-source-filled",
    )
    fill_and_check(
        boxes,
        "Output Directory",
        "Choose Output Directory",
        str(output_dir),
        f"test-{label}",
        f"{label}-output-filled",
    )

    # Only in the window, below the form: text such as a desktop icon's "GTFS Validator" label
    # must not match.
    form_end = boxes["Choose Output Directory"]
    validate_box = read_screen(app_window=True).find(
        "Validate", below_right_of=(form_end[0], form_end[3])
    )
    if not validate_box:
        read_screen(f"{label}-no-validate-button")
        raise UiTestFailure("Validate button not on screen")
    click_validate(validate_box, output_dir, label)
    wait_for_report(output_dir, label)

    check_system_errors(output_dir)
    check_validated_source(output_dir, source)
    fingerprint = check_report(load_report(output_dir))
    check_app_log()
    return fingerprint


def error_dialog_shown(screen):
    return screen.find("non-recoverable error") is not None


def click_validate(validate_box, output_dir, label):
    """Clicks Validate, and once more if the validation shows no sign of starting."""
    for attempt in (1, 2):
        pyautogui.click(*center(validate_box))
        deadline = time.monotonic() + VALIDATION_START_SECONDS
        while time.monotonic() < deadline:
            if (output_dir / "report.json").exists() or app_log_error():
                return
            screen = read_screen()
            if screen.find("Validation is running") or error_dialog_shown(screen):
                return
            time.sleep(0.5)
        read_screen(f"{label}-validate-click-{attempt}")
        print(
            f"The validation did not start after clicking Validate (attempt {attempt})"
        )
    raise UiTestFailure("the validation did not start after clicking Validate twice")


def wait_for_report(output_dir, label):
    deadline = time.monotonic() + VALIDATION_TIMEOUT_SECONDS
    last_screen_check = 0.0
    while not all((output_dir / f).exists() for f in ("report.json", "report.html")):
        if time.monotonic() > deadline:
            read_screen(f"{label}-validation-timeout")
            raise UiTestFailure(f"no report after {VALIDATION_TIMEOUT_SECONDS}s")
        # The app logs an error before showing its error dialog, and the log does not depend
        # on OCR reading the dialog over the windows behind it.
        error = app_log_error()
        if error:
            read_screen(f"{label}-error")
            raise UiTestFailure(f"the app logged: {error}")
        if time.monotonic() - last_screen_check > 3:
            last_screen_check = time.monotonic()
            if error_dialog_shown(read_screen()):
                read_screen(f"{label}-error-dialog")
                raise UiTestFailure("the app showed 'A non-recoverable error occurred'")
        time.sleep(0.5)


class _LoopbackHTTPServer(http.server.ThreadingHTTPServer):
    def server_bind(self):
        # HTTPServer.server_bind looks up the host name, which makes macOS ask whether Python may
        # find devices on local networks, and that prompt covers the app.
        socketserver.TCPServer.server_bind(self)
        self.server_name, self.server_port = self.server_address[:2]


def serve_folder(folder):
    """Serves `folder` over HTTP on a free port of 127.0.0.1; returns the base URL."""
    handler = functools.partial(
        http.server.SimpleHTTPRequestHandler, directory=str(folder)
    )
    server = _LoopbackHTTPServer(("127.0.0.1", 0), handler)
    threading.Thread(target=server.serve_forever, daemon=True).start()
    return f"http://127.0.0.1:{server.server_address[1]}"


def feed_sources(feed):
    """Returns the ZIP, an extracted folder and a local URL of `feed`, by label."""
    feed = feed.resolve()
    folder = (
        pathlib.Path(tempfile.mkdtemp(prefix="ui-test-feed-")) / "sample-feed-folder"
    )
    with zipfile.ZipFile(feed) as archive:
        archive.extractall(folder)
    return {
        "zip": str(feed),
        "folder": str(folder),
        "url": f"{serve_folder(feed.parent)}/{feed.name}",
    }


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("--app", required=True)
    parser.add_argument("--feed", required=True, type=pathlib.Path)
    parser.add_argument(
        "--inputs",
        default="zip,folder,url",
        help="Comma-separated input types to validate, from zip, folder and url.",
    )
    args = parser.parse_args()
    inputs = args.inputs.split(",")

    print(f"Screen size {pyautogui.size()}, screenshots in {SCREENSHOTS_DIR}")
    failed = False
    reference = None
    for label, source in feed_sources(args.feed).items():
        if label not in inputs:
            continue
        print(f"::group::{label}: {source}")
        try:
            fingerprint = validate(args.app, source, label)
            if reference is None:
                reference = (label, fingerprint)
            elif fingerprint != reference[1]:
                raise UiTestFailure(
                    f"the report differs from the {reference[0]} report: "
                    f"{fingerprint} != {reference[1]}"
                )
            print(f"{label}: report checked, {fingerprint['counts']}")
        except Exception as e:
            print(f"::error::{label} ({source}): {type(e).__name__}: {e}")
            failed = True
            try:
                save_screenshot(grab_screen(), f"{label}-failure")
            except Exception as screenshot_error:
                print(f"No failure screenshot: {screenshot_error}")
        finally:
            quit_apps()
            if APP_LOG.exists():
                SCREENSHOTS_DIR.mkdir(parents=True, exist_ok=True)
                shutil.copy(APP_LOG, SCREENSHOTS_DIR / f"{label}-run.log")
            print("::endgroup::")
    return 1 if failed else 0


if __name__ == "__main__":
    sys.exit(main())
