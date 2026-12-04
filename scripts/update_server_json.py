#!/usr/bin/env python3
import json
import os
import re


def get_changelog(version):
    if not os.path.exists("CHANGELOGS.md"):
        return f"- Release {version}\n- Bug fixes and improvements"
    try:
        with open("CHANGELOGS.md", "r", encoding="utf-8") as f:
            content = f.read().replace("\r\n", "\n")
        pattern = rf"(?:^|\n)-\s+\*\*v?{re.escape(version)}(?=$|[\s(\*])[^\*]*\*\*(.*?)(?=\n-\s+\*\*v?[0-9]|\Z)"
        match = re.search(pattern, content, re.DOTALL)
        if match:
            lines = [line.strip() for line in match.group(1).strip().splitlines() if line.strip()]
            if lines:
                return "\n".join(lines)
    except Exception:
        pass
    return f"- Release {version}\n- Bug fixes and improvements"


def find_release_apk():
    root = os.path.join("androidApp", "build", "outputs", "apk", "release")
    if not os.path.isdir(root):
        return ""
    apks = []
    for dirpath, _, filenames in os.walk(root):
        for name in filenames:
            if name.endswith(".apk"):
                apks.append(os.path.join(dirpath, name))
    apks.sort()
    for path in apks:
        if not path.endswith("-unsigned.apk"):
            return path
    return apks[0] if apks else ""


def format_file_size(num_bytes):
    if num_bytes >= 1024 * 1024:
        return f"{num_bytes / (1024 * 1024):.1f} MB"
    if num_bytes >= 1024:
        return f"{max(1, num_bytes // 1024)} KB"
    return f"{num_bytes} B"


def main():
    apk = find_release_apk()
    size = "0.0 MB"
    if apk and os.path.exists(apk):
        size = format_file_size(os.path.getsize(apk))

    clean_ver = os.environ.get("CLEAN_VER", "1.0.0")
    ver_tag = os.environ.get("VER_TAG", f"v{clean_ver}")
    new_tag = os.environ.get("NEW_TAG", f"kmp-{ver_tag}")
    vcode = int(os.environ.get("APP_VERSION_CODE", "10000"))
    apk_url = f"https://github.com/paregi12/AnimeTV/releases/download/{new_tag}/animetv.apk"
    appnote = get_changelog(clean_ver)

    data = {
        "domain": "gotaku.to",
        "update": clean_ver,
        "appnum": vcode,
        "appver": clean_ver,
        "appsize": size,
        "appurl": apk_url,
        "appnote": appnote,
        "pcnum": vcode,
        "pcver": clean_ver,
        "pcsize": size,
        "pcurl": apk_url,
        "pcnote": f"AnimeTV KMP {clean_ver} update",
    }

    with open("server.json", "w", encoding="utf-8") as f:
        json.dump(data, f, indent=2)
        f.write("\n")
    print(f"Updated server.json to version {clean_ver} ({size})")


if __name__ == "__main__":
    main()
