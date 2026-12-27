"""Read actual Gradle and Deno JUnit reports. Missing or incomplete evidence fails verification."""
import argparse
import json
from pathlib import Path
import re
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


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("directory", type=Path)
    parser.add_argument("--fixture", action="store_true")
    args = parser.parse_args()
    root = args.directory
    gradle = (root / "gradle.log").read_text()
    results = {}
    modules = ["shared", "androidApp"] + (["cursorFixture"] if args.fixture else [])
    for mod in modules:
        task = re.search(rf"^> Task :{mod}:testDebugUnitTest([^\n]*)$", gradle, re.M)
        if not task or task[1].strip() not in ("", "UP-TO-DATE", "FROM-CACHE", "FAILED"):
            raise ValueError(f"{mod} test task unverified")
        reports = root / mod
        if not reports.exists():
            reports = Path(mod, "build/test-results/testDebugUnitTest")
        results[mod] = dict(run=task[1].strip() or "executed", suites=summarize(reports.glob("TEST-*.xml")))
    edge = (root / "edge.log").read_text()
    summary = re.search(r"(\d+) passed \| (\d+) failed", edge)
    if not summary:
        raise ValueError("Deno did not finish")
    results["edge"] = dict(run="executed", suites=summarize([root / "edge.xml"]))
    bad = False
    for mod, entry in results.items():
        tests = entry["suites"]
        totals = {k: sum(t[k] for t in tests) for k in tests[0] if k != "suite"}
        if mod == "edge" and (totals["passed"] != int(summary[1]) or
                              sum(totals[k] for k in ("failed", "errored", "timed_out")) != int(summary[2])):
            raise ValueError("Deno console and XML totals disagree")
        entry["totals"] = totals
        print(mod, entry["run"], totals)
        bad |= any(totals[k] for k in ("failed", "errored", "timed_out"))
    (root / "results.json").write_text(json.dumps(results, indent=2) + "\n")
    raise SystemExit(int(bad))


if __name__ == "__main__":
    main()
