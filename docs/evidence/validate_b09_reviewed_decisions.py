#!/usr/bin/env python3
"""Assert the bounded B09 naming review against its unchanged evidence sources."""
import json
import re
from urllib.parse import urlsplit
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
EVIDENCE = ROOT / "docs/evidence"


def unique_object(pairs):
    result = {}
    for key, value in pairs:
        assert key not in result, f"Duplicate JSON key: {key}"
        result[key] = value
    return result


def load(path: Path):
    return json.loads(path.read_text(encoding="utf-8"), object_pairs_hook=unique_object)


def resolve(reference: str):
    if reference.startswith("https://"):
        url = urlsplit(reference)
        assert url.hostname in {"tasker.joaoapps.com", "developer.android.com"}
        assert url.path and not url.username and not url.password, reference
        return None  # Offline validator checks URL shape, not live HTTP availability.
    path, separator, fragment = reference.partition("#")
    ranged = re.fullmatch(r"(.+):(\d+)-(\d+)", path)
    if ranged:
        path, first, last = ranged.groups()
    source = (ROOT / path).resolve()
    assert source.is_relative_to(ROOT) and source.is_file(), reference
    if ranged:
        assert not separator and 1 <= int(first) <= int(last) <= len(source.read_text(encoding="utf-8").splitlines()), reference
        return None
    assert separator and fragment, reference
    if source.suffix != ".json":
        assert re.fullmatch(r"\d+(?:\.\d+)*", fragment), reference
        assert re.search(r"^#{2,6} " + re.escape(fragment) + r"(?:\. | )", source.read_text(encoding="utf-8"), re.MULTILINE), reference
        return None
    value = load(source)
    for token in fragment.removeprefix("/").split("/"):
        token = token.replace("~1", "/").replace("~0", "~")
        value = value[int(token)] if isinstance(value, list) else value[token]
    return value

def validate_supplement(review):
    supplement = load(EVIDENCE / "b09-reviewed-compat-contracts.json")
    ids = {"label-presence", "boolean-prose-count", "cn-dialog-category", "priority-defaults", "global-array-events", "errmsg-lifecycle", "regex-bounded-execution"}
    rows = supplement["decisions"]
    assert len(rows) == len({row["id"] for row in rows}) == 7
    assert {row["id"] for row in rows} == ids
    supersedes = supplement["supersedes"]
    assert resolve(supersedes["source"]) == review["semanticContradictions"]
    assert supersedes["onlyDecisionIds"] == sorted(ids)
    assert supersedes["preserves"] == ["modernDecisions", "contextFieldDecisions"]
    assert supersedes["unlistedDecisionsRemainUnchanged"] is True
    vocabulary = set(review["decisionVocabulary"])
    assert set(supplement["decisionVocabulary"]) == vocabulary
    counts = dict.fromkeys(vocabulary, 0)
    blocked = 0
    for row in rows:
        assert row["reason"].strip() and row["sources"]
        assert len(row["sources"]) == len(set(row["sources"]))
        for source in row["sources"]:
            resolve(source)
        for key in ("decision", "safetyDecision", "documentedSubsetDecision"):
            if key in row:
                assert row[key] is None or row[key] in vocabulary, (row["id"], key)
        if row["decision"] is None:
            blocked += 1
            assert row["status"].startswith("blocked-")
            assert row.get("requiredProbes") or row.get("compatibilityRequirement")
        else:
            counts[row["decision"]] += 1
            assert row["status"].startswith("design-decided")
            assert row["contract"].strip() and row["acceptanceCases"]
    assert supplement["summary"]["primaryDesignDecisions"] == counts
    assert supplement["summary"]["primaryDecisionsStillNull"] == blocked == 4
    assert supplement["summary"]["b09FullyClosed"] is False
    assert supplement["implementationStatus"] == "NOT_ASSESSED"
    assert supplement["acceptanceStatus"] == "NOT_EXECUTED"
    assert supplement["summary"]["validatorScope"] == "Both naming and supplemental design artifacts: offline structure, duplicate keys, local sources/pointers, coverage and decision vocabulary only; not implementation or native acceptance"
    for invalid in ('{"decision":"adopt","decision":"rename"}', '{"nested":{"x":1,"\\u0078":2}}'):
        try:
            json.loads(invalid, object_pairs_hook=unique_object)
        except AssertionError:
            pass
        else:
            raise AssertionError("Duplicate-key rejection self-check failed")
    print("PASS: supplement7/7; design decisions3, blocked4; supersedes/local sources/pointers/vocabulary/duplicate-key rejection checked; HTTPS references syntax-only")



def main():
    review = load(EVIDENCE / "b09-reviewed-decisions.json")
    modern = load(EVIDENCE / "tasker-6.7.9-modern-action-registry.json")
    context = load(EVIDENCE / "tasker-6.7.9-event-state-parameter-schema.json")
    audit = load(EVIDENCE / "tasker-6.7.9-b09-decision-audit.json")
    assert set(review["decisionVocabulary"]) == {"adopt", "rename", "diverge"}
    assert review["apkSha256"] == modern["officialApk"]["sha256"]
    for source in review["policySources"]:
        resolve(source)
    rows = review["modernDecisions"]
    identities = [(row["code"], row["nameKey"]) for row in rows]
    expected = [(row["code"], row["nameKey"]) for row in modern["taktDecisionRename"]]
    assert len(identities) == len(set(identities)) == 76
    assert set(identities) == set(expected)
    assert len({row["stableId"] for row in rows}) == 76
    reason_count = 0
    for row in rows:
        source = resolve(row["source"])
        hint = resolve(row["hintSource"])
        assert all(row[key] == source[key] for key in ("code", "nameKey", "nameLabel", "helpToken", "category"))
        assert (row["code"], row["nameKey"]) == (hint["code"], hint["nameKey"])
        assert row["decision"] == "rename" and row["status"] == "decided"
        assert row["semanticAlias"] is False and row["reason"].strip()
        assert len(row["decisions"]) == len(hint["reasons"])
        for actual, fact in zip(row["decisions"], hint["reasons"]):
            reason_count += 1
            assert actual["decision"] == "rename"
            assert actual["scope"] == "wording-and-identity-provenance-only"
            assert actual["fact"] == resolve(actual["source"]) == fact
            assert actual["target"] and actual["reason"].strip()
            if fact["kind"] == "field-key-label-wording-drift":
                field = next(field for field in source["fields"] if field["index"] == fact["index"])
                assert all(field[key] == fact[key] for key in ("labelKey", "label"))
                assert actual["target"]["nativeIndex"] == field["index"]
                assert actual["target"]["displayLabel"] == field["label"]
            elif fact["kind"] == "nameKey-helpToken-drift":
                assert actual["target"]["helpToken"] == source["helpToken"] == fact["helpToken"]
            elif fact["kind"] == "category-key-label-wording-drift":
                assert (fact["categoryKey"], fact["categoryLabel"]) == (source["category"]["key"], source["category"]["label"])
                assert actual["target"]["membership"] == "unchanged"
            elif fact["kind"] == "blank-category-label":
                assert source["category"]["label"] == ""
                assert actual["target"]["namespace"] == "action"
            elif fact["kind"] == "public-constant-nameKey-drift":
                assert actual["target"]["publicConstant"] == fact["publicConstant"]
            else:
                assert fact["kind"] == "label-nameKey-wording-drift"
    fields = review["contextFieldDecisions"]
    keys = [(row["kind"], row["code"], row["fieldIndex"]) for row in fields]
    expected_fields = {(row["recordType"], row["code"], row["fieldIndex"]) for row in context["fields"] if row.get("taktDecision") == "rename"}
    assert len(keys) == len(set(keys)) == 15 and set(keys) == expected_fields
    for row in fields:
        source = resolve(row["source"])
        assert row["kind"] == source["recordType"]
        assert all(row[key] == source[key] for key in ("code", "nameKey", "fieldIndex", "labelKey", "label"))
        assert row["decision"] == "rename" and row["status"] == "decided"
        assert row["semanticAlias"] is False and row["reason"].strip()
        assert row["target"]["stableId"].startswith(row["kind"] + ".")
    conflicts = review["semanticContradictions"]
    assert len(conflicts) == len(audit["unresolvedContradictions"])
    assert len({row["item"] for row in conflicts}) == len(conflicts)
    for row in conflicts:
        source = resolve(row["source"])
        assert row["item"] == source["item"] and row["decision"] == source["decision"]
        assert row["decision"] is None or row["decision"] in review["decisionVocabulary"]
        assert row["reason"].strip() and row["requiredEvidence"].strip()
        assert row["status"] == ("blocked" if row["decision"] is None else "decided-with-existing-scope")
    blocked = sum(row["decision"] is None for row in conflicts)
    assert review["summary"] == {"modernNamingDecided": 76, "contextFieldNamingDecided": 15, "semanticBlocked": blocked, "b09FullyClosed": False}
    print(f"PASS: 76 modern naming decisions ({reason_count} reasons), 15 context field decisions; {blocked} semantic contradictions remain blocked; sources and vocabulary checked")
    validate_supplement(review)


if __name__ == "__main__":
    main()
