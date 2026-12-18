from pathlib import Path
import sys
from xml.etree import ElementTree


def results(directory):
    cases = {}
    for report in Path(directory).glob("TEST-*.xml"):
        for case in ElementTree.parse(report).iter("testcase"):
            key = (case.attrib["classname"], case.attrib["name"])
            cases[key] = next(
                (tag for tag in ("failure", "error", "skipped") if case.find(tag) is not None),
                "passed",
            )
    return cases


zonky, postgres = (results(path) for path in sys.argv[1:])
if not zonky or not postgres:
    sys.exit("Cannot compare PostgreSQL test runs because one or both reports are missing.")

differences = [
    (case, zonky.get(case, "missing"), postgres.get(case, "missing"))
    for case in sorted(zonky.keys() | postgres.keys())
    if zonky.get(case) != postgres.get(case)
]
print(f"Zonky ran {len(zonky)} cases. PostgreSQL 17 ran {len(postgres)} cases.")
for (suite, case), original, candidate in differences:
    print(f"- {suite}.{case} — Zonky {original}, PostgreSQL 17 {candidate}")
if not differences:
    print("No test outcome differences.")
sys.exit(bool(differences))
