"""Offline regression tests for the acceptance workflows. Requires PyYAML."""

import io
import json
import subprocess
import unittest
import zipfile
from pathlib import Path
from unittest.mock import mock_open, patch

import yaml


def workflow(name):
    path = Path(__file__).resolve().parents[1] / "workflows" / (name + ".yml")
    return yaml.load(path.read_text(encoding="utf-8"), Loader=yaml.BaseLoader)


class ForkCommentTest(unittest.TestCase):
    def test_permissions_and_events(self):
        producer = workflow("acceptance_test")
        steps = producer["jobs"]["compare-outputs"]["steps"]
        direct = next(s for s in steps if s.get("name") == "Comment Pull Request")
        self.assertIn("github.event.pull_request.head.repo.full_name == github.repository", direct["if"])
        self.assertIn("github.event_name == 'pull_request'", direct["if"])
        consumer = workflow("comment_fork_acceptance")
        self.assertEqual(consumer["on"]["workflow_run"]["workflows"], [producer["name"]])
        job = consumer["jobs"]["comment"]
        self.assertEqual(job["permissions"], {"actions": "read", "pull-requests": "write"})
        self.assertIn("workflow_run.event == 'pull_request'", job["if"])
        self.assertIn("workflow_run.workflow_id == 9725031", job["if"])
        self.assertIn("head_repository.id != github.event.repository.id", job["if"])
        self.assertEqual(len(job["steps"]), 1)
        self.assertEqual(job["steps"][0]["shell"], "python")

    def setUp(self):
        self.run_info = dict(id=7, run_attempt=2, head_repository=dict(id=8, full_name="user/fork"),
                             head_branch="topic", head_sha="abc", conclusion="failure",
                             html_url="https://example.org/run")
        self.pr = dict(number=42, draft=False, head=dict(repo=dict(id=8), ref="topic", sha="abc"))
        self.artifact = dict(id=9, name="fork-summary-2", expired=False, size_in_bytes=500)

    def publish(self, pulls, artifacts, summary="test", *, raw=None, pages=None,
                filename="acceptance_report_summary.md"):
        data = io.BytesIO()
        with zipfile.ZipFile(data, "w", zipfile.ZIP_DEFLATED) as archive:
            archive.writestr(filename, summary)
        responses = [json.dumps(pulls), json.dumps(dict(artifacts=artifacts)),
                     raw if raw is not None else data.getvalue(), json.dumps(pages or [[]])]
        script = workflow("comment_fork_acceptance")["jobs"]["comment"]["steps"][0]["run"]
        event = json.dumps(dict(workflow_run=self.run_info))
        with patch.dict("os.environ", GITHUB_REPOSITORY="org/repo", GITHUB_EVENT_PATH="event"), \
             patch("builtins.open", mock_open(read_data=event)), \
             patch.object(subprocess, "check_output", side_effect=responses) as get, \
             patch.object(subprocess, "run") as post:
            try:
                exec(script, {})
            except SystemExit as stop:
                if stop.code != 0:
                    post.assert_not_called()
                    raise
            except zipfile.BadZipFile:
                post.assert_not_called()
                raise
            if post.called:
                self.assertIn("repos/org/repo/actions/runs/7/artifacts?name=fork-summary-2",
                              get.call_args_list[1].args[0])
                post.assert_called_once()
                self.assertIn("repos/org/repo/issues/42/comments", post.call_args.args[0])
                return json.loads(post.call_args.kwargs["input"])["body"]

    def test_failed_comparison_and_untrusted_markdown(self):
        body = self.publish([self.pr], [self.artifact], "# title\n@someone\n" + "x" * 70000)
        self.assertIn("failure", body)
        self.assertIn("    # title\n    @someone", body)
        self.assertLessEqual(len(body), 65536)
        self.assertIn("full report", body)

    def test_success_and_invalid_artifacts(self):
        self.run_info["conclusion"] = "success"
        self.assertIn("success", self.publish([self.pr], [self.artifact]))
        for change in (dict(expired=True), dict(name="fork-summary-1"), dict(size_in_bytes=1048577)):
            with self.assertRaisesRegex(SystemExit, "Invalid fork summary"):
                self.publish([self.pr], [dict(self.artifact, **change)])

    def test_bad_archives(self):
        with self.assertRaises(zipfile.BadZipFile):
            self.publish([self.pr], [self.artifact], raw=b"invalid zip")
        with self.assertRaisesRegex(SystemExit, "Unexpected"):
            self.publish([self.pr], [self.artifact], filename="../unexpected")
        with self.assertRaisesRegex(SystemExit, "Ambiguous"):
            self.publish([self.pr], [self.artifact, self.artifact])

    def test_replayed_event_and_new_attempt(self):
        body = self.publish([self.pr], [self.artifact])
        comment = dict(user=dict(login="github-actions[bot]"), body=body)
        self.assertIsNone(self.publish([self.pr], [self.artifact], pages=[[], [comment]]))
        comment["body"] = "<!-- fork-summary:7:1 -->"
        self.assertEqual(body, self.publish([self.pr], [self.artifact], pages=[[comment]]))
        comment.update(user=dict(login="someone"), body=body)
        self.assertEqual(body, self.publish([self.pr], [self.artifact], pages=[[comment]]))

    def test_stale_commit(self):
        self.run_info["head_sha"] = "previous"
        self.assertIsNone(self.publish([self.pr], [self.artifact]))

    def test_missing_or_ambiguous_target(self):
        for pulls in ([], [self.pr, self.pr], [dict(self.pr, draft=True)]):
            self.assertIsNone(self.publish(pulls, [self.artifact]))
        for change in (dict(repo=dict(id=99)), dict(repo=None), dict(ref="other"), dict(sha="old")):
            pr = dict(self.pr, head=dict(self.pr["head"], **change))
            self.assertIsNone(self.publish([pr], [self.artifact]))
        self.assertIsNone(self.publish([self.pr], []))


if __name__ == "__main__":
    unittest.main()
