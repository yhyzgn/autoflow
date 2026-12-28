#!/usr/bin/env python3
"""Validate the native closure evidence index without modifying project files."""

from __future__ import annotations

import hashlib
import json
import re
import sys
from pathlib import Path
from xml.etree import ElementTree

ROOT = Path(__file__).resolve().parents[3]
INDEX = Path(__file__).with_name("closure-facts.json")
EXPECTED_APK = "4b8122b77b2ab5ce2476764f28b5778fd452ddd28a4331ce646e7649ce35aa06"
EXPECTED_BLOCKERS = {"B02", "B05", "B07", "B08", "B09", "B12"}
SHA256 = re.compile(r"[0-9a-f]{64}\Z")


def unique_object(pairs: list[tuple[str, object]]) -> dict[str, object]:
    result: dict[str, object] = {}
    for key, value in pairs:
        if key in result:
            raise ValueError(f"duplicate JSON key: {key!r}")
        result[key] = value
    return result


def main() -> int:
    try:
        data = json.loads(INDEX.read_text(encoding="utf-8"), object_pairs_hook=unique_object)
        if data["schemaVersion"] != 1 or data["pinnedReference"]["apkSha256"] != EXPECTED_APK:
            raise ValueError("schema version or APK pin mismatch")
        if data["pinnedReference"]["nativeWaitCapture"]["api"] != 30:
            raise ValueError("native UI capture boundary must remain API30")
        if set(data["blockers"]) != EXPECTED_BLOCKERS:
            raise ValueError("blocker coverage must match the requested six gates")

        seen: set[str] = set()
        for artifact in data["artifacts"]:
            rel = artifact["path"]
            if rel in seen:
                raise ValueError(f"duplicate artifact path: {rel}")
            seen.add(rel)
            path = (ROOT / rel).resolve()
            if ROOT.resolve() not in path.parents:
                raise ValueError(f"path escapes repository: {rel}")
            if not path.is_file():
                raise FileNotFoundError(f"missing evidence path: {rel}")
            expected = artifact["sha256"]
            if not isinstance(expected, str) or not SHA256.fullmatch(expected):
                raise ValueError(f"invalid SHA-256 for {rel}")
            actual = hashlib.sha256(path.read_bytes()).hexdigest()
            if actual != expected:
                raise ValueError(f"SHA-256 mismatch for {rel}: {actual}")
        def check_referenced_paths(value: object) -> None:
            if isinstance(value, dict):
                for child in value.values():
                    check_referenced_paths(child)
            elif isinstance(value, list):
                for child in value:
                    check_referenced_paths(child)
            elif isinstance(value, str) and value.startswith(("docs/", "core/")):
                referenced = (ROOT / value).resolve()
                if ROOT.resolve() not in referenced.parents or not referenced.is_file():
                    raise FileNotFoundError(f"missing or unsafe referenced path: {value}")

        check_referenced_paths(data)
        installed_hash = (ROOT / "docs/evidence/tasker-6.7.9-native-closure/installed-apk.sha256").read_text(encoding="utf-8")
        if not installed_hash.startswith(EXPECTED_APK + " "):
            raise ValueError("installed APK hash record does not match pinned APK")
        minimal_provenance = json.loads((ROOT / "docs/evidence/tasker-6.7.9-native-closure/minimal-wait-provenance.json").read_text(encoding="utf-8"), object_pairs_hook=unique_object)
        representative_provenance = json.loads((ROOT / "docs/evidence/tasker-6.7.9-native-closure/representative-provenance.json").read_text(encoding="utf-8"), object_pairs_hook=unique_object)
        if minimal_provenance["sha256"] != hashlib.sha256((ROOT / "docs/evidence/tasker-6.7.9-native-closure/NativeWaitMinimal.tsk.xml").read_bytes()).hexdigest():
            raise ValueError("minimal Wait provenance hash mismatch")
        if representative_provenance["sha256"] != hashlib.sha256((ROOT / "docs/evidence/tasker-6.7.9-native-closure/NativeRepresentative.tsk.xml").read_bytes()).hexdigest():
            raise ValueError("representative provenance hash mismatch")
        if minimal_provenance["apkSha256"] != EXPECTED_APK or representative_provenance["apkSha256"] != EXPECTED_APK:
            raise ValueError("native provenance does not match pinned APK")

        minimal = ElementTree.parse(ROOT / "docs/evidence/tasker-6.7.9-native-closure/NativeWaitMinimal.tsk.xml").getroot()
        minimal_action = minimal.find("./Task/Action")
        if minimal_action is None or minimal_action.findtext("code") != "30":
            raise ValueError("authentic minimal export is not one Wait code 30")
        minimal_values = [node.attrib.get("val") for node in minimal_action if node.tag == "Int"]
        if minimal_values != ["0", "1", "0", "0", "0"]:
            raise ValueError(f"unexpected authentic Wait values: {minimal_values}")

        representative = ElementTree.parse(ROOT / "docs/evidence/tasker-6.7.9-native-closure/NativeRepresentative.tsk.xml").getroot()
        rep_task = representative.find("./Task")
        rep_actions = [] if rep_task is None else rep_task.findall("./Action")
        if [action.findtext("code") for action in rep_actions] != ["30", "523", "20"]:
            raise ValueError("unexpected representative action codes")
        if rep_task is None or rep_task.findtext("id") != "3":
            raise ValueError("representative task identity differs from expected source path")
        wait = rep_actions[0]
        if wait.findtext("label") != "NativeLabel" or wait.findtext("se") != "false":
            raise ValueError("representative common fields changed")
        condition = wait.find("./ConditionList/Condition")
        if condition is None or [condition.findtext(name) for name in ("lhs", "op", "rhs")] != ["%leftleft", "2", "fixture"]:
            raise ValueError("representative If configuration changed")
        img = rep_actions[1].find("./Img")
        launch_app = rep_actions[2].find("./App/appPkg")
        if img is None or img.findtext("pkg") != "net.dinglisch.android.taskerm" or launch_app is None or launch_app.text != "net.dinglisch.android.taskerm":
            raise ValueError("representative Notify icon or Launch App target changed")

        fact_ids = {fact["id"] for fact in data["facts"]}
        expected_fact_ids = {
            "native-wait-minimal-roundtrip-export", "native-representative-configuration",
            "wait-visible-field-and-helper-map", "wait-static-runtime-chain", "priority-probe-existing-capture",
        }
        if fact_ids != expected_fact_ids:
            raise ValueError("native fact coverage differs from the expected closure set")
        if data["overall"]["fullyClosedBlockers"] or data["overall"]["a2Frozen"] is not False:
            raise ValueError("unsupported blocker closure or A2 freeze claim")
        if any("open" not in status["status"] for status in data["blockers"].values()):
            raise ValueError("a blocker status claims closure")
        if data["nativeRepresentativeMapping"]["executionStatus"] != "NOT_RUN":
            raise ValueError("static mapping must not claim execution")

        print(f"PASS: duplicate-key JSON; {len(seen)} evidence paths exist and match SHA-256; authentic Wait/Representative XML facts, APK pin, API30 boundary, six requested blockers, static-only mapping and open-status assertions valid")
        return 0
    except (AssertionError, KeyError, OSError, TypeError, ValueError, json.JSONDecodeError) as exc:
        print(f"FAIL: {exc}", file=sys.stderr)
        return 1


if __name__ == "__main__":
    raise SystemExit(main())
