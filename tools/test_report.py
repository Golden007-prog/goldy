"""Read actual Gradle and Deno JUnit reports. Missing or incomplete evidence fails verification."""
import argparse
import json
from pathlib import Path
import re
import shutil
import xml.etree.ElementTree as ET


def summarize(files):
    suites = []
    for path in files:
        for suite in ET.parse(path).iter("testsuite"):
            tests = suite.findall("testcase")
            if not tests or len(tests) != int(suite.attrib["tests"]):
                raise ValueError(f"Missing or incomplete tests in {path}")
            counts = dict(passed=0, failed=0, errored=0, skipped=0, timed_out=0)
            for case in tests:
                status = "passed"
                for tag, key in (("skipped", "skipped"), ("failure", "failed"), ("error", "errored")):
                    event = case.find(tag)
                    if event is None:
                        continue
                    status = key
                    if tag != "skipped" and re.search(r"TimeoutException|TestTimedOut|timed out",
                                                      str(event.attrib), re.I):
                        status = "timed_out"
                    break
                counts[status] += 1
            suites.append(dict(suite=suite.attrib["name"], **counts))
    if not suites:
        raise ValueError("No completed JUnit reports")
    return suites


def capture(root, modules, project=Path(".")):
    """Freeze reports immediately after the requested Gradle run, even if a sibling task failed."""
    started = (root / "gradle.started").stat().st_mtime_ns
    for mod in modules:
        destination = root / mod
        destination.mkdir()
        for path in (project / mod / "build/test-results/testDebugUnitTest").glob("TEST-*.xml"):
            if not path.is_symlink() and path.stat().st_mtime_ns > started:
                shutil.copy2(path, destination / path.name)


def report(root, modules):
    results = {}
    bad = False
    for mod in [*modules, "edge"]:
        try:
            if mod == "edge":
                summary = re.search(r"(\d+) passed \| (\d+) failed", (root / "edge.log").read_text())
                if not summary:
                    raise ValueError("Deno did not finish")
                state = "executed"
                suites = summarize([root / "edge.xml"])
            else:
                gradle = (root / "gradle.log").read_text()
                tasks = re.findall(rf"^> Task :{mod}:testDebugUnitTest([^\n]*)$", gradle, re.M)
                if not tasks or tasks[-1].strip() not in ("", "UP-TO-DATE", "FROM-CACHE", "FAILED"):
                    raise ValueError(f"{mod} test task did not complete")
                state = tasks[-1].strip() or "executed"
                # Only the per-run snapshot is authoritative. Never fall back to a mutable build directory.
                suites = summarize(sorted((root / mod).glob("TEST-*.xml")))
            totals = {k: sum(t[k] for t in suites) for k in suites[0] if k != "suite"}
            if mod == "edge" and (totals["passed"] != int(summary[1]) or
                                  sum(totals[k] for k in ("failed", "errored", "timed_out")) != int(summary[2])):
                raise ValueError("Deno console and XML totals disagree")
            results[mod] = dict(run=state, suites=suites, totals=totals)
            print(mod, state, totals)
            bad |= state == "FAILED" or any(totals[k] for k in ("failed", "errored", "timed_out"))
        except (ValueError, KeyError, OSError, ET.ParseError) as exc:
            bad = True
            results[mod] = dict(run="unverified", reason=str(exc), suites=[], totals=None)
            print(mod, "unverified", exc)
    (root / "results.json").write_text(json.dumps(results, indent=2) + "\n")
    return int(bad)


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("directory", type=Path)
    parser.add_argument("--fixture", action="store_true")
    parser.add_argument("--capture", action="store_true")
    args = parser.parse_args()
    modules = ["shared", "androidApp"] + (["cursorFixture"] if args.fixture else [])
    if args.capture:
        capture(args.directory, modules)
    else:
        raise SystemExit(report(args.directory, modules))


if __name__ == "__main__":
    main()
