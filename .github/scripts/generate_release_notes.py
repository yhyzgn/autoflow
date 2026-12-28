#!/usr/bin/env python3
"""Generate bilingual (Chinese / English) categorized GitHub Release notes."""

from __future__ import annotations

import argparse
import re
import subprocess
import sys
from datetime import datetime, timezone
from pathlib import Path

CATEGORIES: list[tuple[str, str, str, tuple[str, ...]]] = [
    ("feat", "新增功能", "Features", ("feat",)),
    ("fix", "问题修复", "Bug Fixes", ("fix",)),
    ("perf", "性能优化", "Performance", ("perf",)),
    ("refactor", "重构与体验优化", "Refactoring", ("refactor", "style")),
    ("docs", "文档更新", "Documentation", ("docs",)),
    ("chore", "工程与构建", "Build / CI / Maintenance", ("build", "ci", "chore", "test")),
    ("other", "其他变更", "Other Changes", ()),
]

COMMIT_PREFIX_RE = re.compile(r"^([a-zA-Z]+)(?:\(([^)]+)\))?(!)?:\s*(.+)$")

ABI_ORDER = ("arm64-v8a", "armeabi-v7a", "x86_64", "x86", "universal")

ABI_DESCRIPTIONS: dict[str, tuple[str, str]] = {
    "arm64-v8a": ("主流 64 位 Android 手机/平板（推荐）", "Modern 64-bit ARM devices (recommended)"),
    "armeabi-v7a": ("较早的 32 位 ARM 设备", "Older 32-bit ARM devices"),
    "x86_64": ("64 位模拟器 / x86_64 设备", "64-bit emulators / x86_64 devices"),
    "x86": ("32 位模拟器 / 老式 x86 设备", "32-bit emulators / legacy x86 devices"),
    "universal": ("全架构通用包（体积较大）", "Universal APK containing all ABIs"),
}


def git(*args: str) -> str:
    res = subprocess.run(
        ["git", *args],
        text=True,
        stdout=subprocess.PIPE,
        stderr=subprocess.DEVNULL,
        check=False,
    )
    return res.stdout.strip() if res.returncode == 0 else ""


def find_previous_tag(current_tag: str) -> str:
    tags = [t.strip() for t in git("tag", "--sort=-creatordate").splitlines() if t.strip()]
    for tag in tags:
        if tag != current_tag:
            return tag
    return ""


def load_commits(prev_tag: str) -> list[tuple[str, str]]:
    rev_range = f"{prev_tag}..HEAD" if prev_tag else "HEAD"
    raw = git("log", rev_range, "--no-merges", "--pretty=format:%h%x1f%s")
    commits: list[tuple[str, str]] = []
    for line in raw.splitlines():
        if "\x1f" not in line:
            continue
        short_hash, subject = line.split("\x1f", 1)
        commits.append((short_hash.strip(), subject.strip()))
    return commits


def classify_commit(subject: str) -> tuple[str, str, str, bool]:
    match = COMMIT_PREFIX_RE.match(subject)
    if not match:
        return "other", "", subject, False
    ctype = match.group(1).lower()
    scope = (match.group(2) or "").strip()
    breaking = bool(match.group(3))
    desc = match.group(4).strip()
    for key, _zh, _en, prefixes in CATEGORIES:
        if ctype in prefixes:
            return key, scope, desc, breaking
    return "other", scope, subject, breaking


def format_bullet(short_hash: str, scope: str, desc: str, breaking: bool) -> str:
    prefix = f"**{scope}**: " if scope else ""
    mark = "**[BREAKING]** " if breaking else ""
    return f"- {mark}{prefix}{desc} (`{short_hash}`)"


def format_size(size_bytes: int) -> str:
    mib = size_bytes / (1024 * 1024)
    return f"{mib:.2f} MiB"


def detect_abi_label(filename: str) -> str:
    low = filename.lower()
    for abi in ABI_ORDER:
        if abi in low:
            return abi
    return "other"


def abi_sort_key(path: Path) -> tuple[int, str]:
    abi = detect_abi_label(path.name)
    idx = ABI_ORDER.index(abi) if abi in ABI_ORDER else len(ABI_ORDER)
    return (idx, path.name)


def main() -> int:
    parser = argparse.ArgumentParser(description="Generate bilingual GitHub Release notes")
    parser.add_argument("--tag", required=True)
    parser.add_argument("--repo", required=True)
    parser.add_argument("--dist-dir", required=True)
    parser.add_argument("--output", required=True)
    parser.add_argument("--prerelease", action="store_true")
    parser.add_argument("--prev-tag", default="")
    parser.add_argument("--version-code", default="")
    args = parser.parse_args()

    prev_tag = args.prev_tag.strip() or find_previous_tag(args.tag)
    commits = load_commits(prev_tag)
    head_sha = git("rev-parse", "--short", "HEAD") or "unknown"
    built_at = datetime.now(timezone.utc).strftime("%Y-%m-%d %H:%M UTC")

    grouped: dict[str, list[str]] = {key: [] for key, *_ in CATEGORIES}
    breaking_items: list[str] = []
    for short_hash, subject in commits:
        key, scope, desc, breaking = classify_commit(subject)
        bullet = format_bullet(short_hash, scope, desc, breaking)
        grouped[key].append(bullet)
        if breaking:
            breaking_items.append(bullet)

    dist_path = Path(args.dist_dir)
    apks = sorted((p for p in dist_path.glob("*.apk") if p.is_file()), key=abi_sort_key)

    channel_zh = "预发布版（抢先版 / 开发版渠道）" if args.prerelease else "正式稳定版（稳定版渠道）"
    channel_en = "Pre-release (Pre-release / Dev channel)" if args.prerelease else "Stable Release (Stable channel)"

    lines: list[str] = [
        f"# 简流 · AutoFlow `{args.tag}`",
        "",
        f"> **发布渠道 / Channel**：{channel_zh} · {channel_en}",
        "",
    ]

    if breaking_items:
        lines.extend([
            "> **⚠️ 破坏性变更 / Breaking Changes**",
            *[f"> {item}" for item in breaking_items],
            "",
        ])

    curated_path = Path(".github") / "release-notes" / f"{args.tag}.md"
    if curated_path.is_file():
        curated = curated_path.read_text(encoding="utf-8").strip()
        if curated:
            lines.extend([
                "---",
                "",
                "## 版本亮点 / Highlights",
                "",
                curated,
                "",
            ])

    lines.extend([
        "---",
        "",
        "## 中文更新内容",
        "",
    ])

    if not commits:
        lines.append("- 维护性发布，无新增代码提交。")
        lines.append("")
    else:
        for key, zh_title, _en_title, _prefixes in CATEGORIES:
            items = grouped[key]
            if not items:
                continue
            lines.append(f"### {zh_title}")
            lines.extend(items)
            lines.append("")

    lines.extend([
        "---",
        "",
        "## English Changelog",
        "",
    ])

    if not commits:
        lines.append("- Maintenance release with no new code commits.")
        lines.append("")
    else:
        for key, _zh_title, en_title, _prefixes in CATEGORIES:
            items = grouped[key]
            if not items:
                continue
            lines.append(f"### {en_title}")
            lines.extend(items)
            lines.append("")

    lines.extend([
        "---",
        "",
        "## 安装包与校验 / Downloads & Checksums",
        "",
        "| 文件 / Asset | 架构 / ABI | 大小 / Size | 适用说明 / Description |",
        "| --- | --- | --- | --- |",
    ])

    for apk in apks:
        abi = detect_abi_label(apk.name)
        zh_desc, en_desc = ABI_DESCRIPTIONS.get(abi, ("Android 安装包", "Android APK"))
        lines.append(f"| `{apk.name}` | `{abi}` | {format_size(apk.stat().st_size)} | {zh_desc} / {en_desc} |")

    lines.extend([
        "| `SHA256SUMS.txt` | — | — | 全部 APK 的 SHA-256 汇总校验文件 / Combined SHA-256 checksums |",
        "| `*.apk.sha256` | — | — | 对应单个 APK 的 SHA-256 校验文件 / Per-APK SHA-256 sidecar |",
        "",
        "### 校验命令 / Verify Checksums",
        "",
        "```sh",
        "# Linux / macOS",
        "sha256sum -c SHA256SUMS.txt",
        "```",
        "",
        "```powershell",
        "# Windows PowerShell",
        "Get-FileHash .\\app-arm64-v8a-release.apk -Algorithm SHA256",
        "```",
        "",
        "### 构建信息 / Build Metadata",
        "",
        "| 项目 / Field | 值 / Value |",
        "| --- | --- |",
        f"| Tag / Version | `{args.tag}`" + (f" (`versionCode {args.version_code}`)" if args.version_code else "") + " |",
        "| Android 兼容性 | `minSdk 26` (Android 8.0) – `targetSdk 36` (Android 16) |",
        f"| Commit | `{head_sha}` |",
        f"| 构建时间 / Built At | `{built_at}` |",
        "| 优化 / Optimization | R8 代码混淆与资源压缩 (`isMinifyEnabled` + `isShrinkResources`) |",
        "",
        "> **安装与更新提示 / Install & Update Notes**",
        "> - 应用内自动更新会自动选择匹配当前设备 ABI 的安装包并校验 SHA-256。",
        "> - 正式包（`dev.neo.autoflow`）与开发包（`dev.neo.autoflow.debug`）可同时安装在同一台设备上。",
        "> - In-app updates automatically pick the matching ABI APK and verify SHA-256.",
        "> - Release (`dev.neo.autoflow`) and Debug (`dev.neo.autoflow.debug`) can coexist on the same device.",
        "",
    ])

    if prev_tag:
        compare_url = f"https://github.com/{args.repo}/compare/{prev_tag}...{args.tag}"
        lines.append(f"**完整变更对比 / Full Changelog**: {compare_url}")
        lines.append("")

    out_path = Path(args.output)
    out_path.parent.mkdir(parents=True, exist_ok=True)
    out_path.write_text("\n".join(lines), encoding="utf-8")
    return 0


if __name__ == "__main__":
    sys.exit(main())
