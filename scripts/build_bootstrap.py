#!/usr/bin/env python3
"""
Automated recursive dependency resolver and packager for xopp-android.
Extracts runtime dependencies directly from official Termux repositories
for any requested architecture (aarch64, x86_64, arm, i686).
"""

import os
import sys
import io
import re
import lzma
import gzip
import shutil
import tarfile
import urllib.request
import urllib.error
import argparse
import json
import hashlib
import subprocess
import datetime
import tempfile
from typing import Dict, Set, List

# Seed packages required for Xournal++ and Matchbox / Openbox
ROOT_PACKAGES = [
    "xournalpp",
    "openbox",
    "xdotool",
    "librsvg",
    "adwaita-icon-theme",
    "shared-mime-info",
    "gtk3"
]

ARCH_MAPPINGS = {
    "aarch64": {"termux": "aarch64", "clang": "aarch64-linux-android26-clang", "abi": "arm64-v8a", "is_64bit": True},
    "arm64": {"termux": "aarch64", "clang": "aarch64-linux-android26-clang", "abi": "arm64-v8a", "is_64bit": True},
    "arm64-v8a": {"termux": "aarch64", "clang": "aarch64-linux-android26-clang", "abi": "arm64-v8a", "is_64bit": True},
    "x86_64": {"termux": "x86_64", "clang": "x86_64-linux-android26-clang", "abi": "x86_64", "is_64bit": True},
    "x86-64": {"termux": "x86_64", "clang": "x86_64-linux-android26-clang", "abi": "x86_64", "is_64bit": True},
    "x64": {"termux": "x86_64", "clang": "x86_64-linux-android26-clang", "abi": "x86_64", "is_64bit": True},
    "arm": {"termux": "arm", "clang": "armv7a-linux-androideabi26-clang", "abi": "armeabi-v7a", "is_64bit": False},
    "armv7": {"termux": "arm", "clang": "armv7a-linux-androideabi26-clang", "abi": "armeabi-v7a", "is_64bit": False},
    "armeabi-v7a": {"termux": "arm", "clang": "armv7a-linux-androideabi26-clang", "abi": "armeabi-v7a", "is_64bit": False},
    "x86": {"termux": "i686", "clang": "i686-linux-android26-clang", "abi": "x86", "is_64bit": False},
    "i686": {"termux": "i686", "clang": "i686-linux-android26-clang", "abi": "x86", "is_64bit": False},
}


class DebExtractor:
    """Minimal in-memory Debian (.deb) archive payload extractor."""
    @staticmethod
    def extract_data_tar(deb_bytes: bytes, dest_dir: str) -> int:
        stream = io.BytesIO(deb_bytes)
        magic = stream.read(8)
        if magic != b"!<arch>\n":
            raise ValueError("Invalid .deb ar archive header")

        installed_size = 0
        extracted = False

        while True:
            header = stream.read(60)
            if len(header) < 60:
                break
            filename = header[:16].decode("ascii", errors="ignore").strip()
            size = int(header[48:58].decode("ascii", errors="ignore").strip())
            file_data = stream.read(size)
            if size % 2 != 0:
                stream.read(1)  # ar 2-byte alignment padding

            if filename.startswith("control.tar"):
                try:
                    if filename.endswith(".xz"):
                        c_tar = tarfile.open(fileobj=io.BytesIO(lzma.decompress(file_data)))
                    elif filename.endswith(".gz"):
                        c_tar = tarfile.open(fileobj=io.BytesIO(file_data), mode="r:gz")
                    else:
                        c_tar = tarfile.open(fileobj=io.BytesIO(file_data))
                    ctrl = c_tar.extractfile("./control") or c_tar.extractfile("control")
                    if ctrl:
                        for line in ctrl.read().decode("utf-8", errors="ignore").splitlines():
                            if line.startswith("Installed-Size:"):
                                installed_size = int(line.split(":", 1)[1].strip()) * 1024
                                break
                except Exception:
                    pass

            elif filename.startswith("data.tar"):
                filename = filename.rstrip("/")
                dest_real = os.path.realpath(dest_dir)

                def _safe_extract(tar_obj):
                    for member in tar_obj.getmembers():
                        if member.isdev():
                            raise RuntimeError(f"Refusing device node in deb archive: {member.name}")
                        if os.path.isabs(member.name):
                            raise RuntimeError(f"Absolute path detected in deb archive: {member.name}")
                        target_path = os.path.normpath(os.path.join(dest_real, member.name))
                        if os.path.commonpath([dest_real, target_path]) != dest_real:
                            raise RuntimeError(f"Tar Slip detected in deb archive: {member.name}")
                        if member.issym() or member.islnk():
                            link_target = member.linkname
                            if os.path.isabs(link_target):
                                if not (link_target.startswith("/data/data/com.termux/files/") or link_target.startswith("/data/user/0/com.termux/files/")):
                                    resolved_link = os.path.normpath(link_target)
                                    if os.path.commonpath([dest_real, resolved_link]) != dest_real:
                                        raise RuntimeError(f"Unsafe absolute symlink in deb archive: {member.name} -> {link_target}")
                            else:
                                resolved_link = os.path.normpath(os.path.join(os.path.dirname(target_path), link_target))
                                if os.path.commonpath([dest_real, resolved_link]) != dest_real:
                                    raise RuntimeError(f"Symlink escape detected in deb archive: {member.name} -> {link_target}")
                    tar_obj.extractall(path=dest_dir, filter='tar')

                if filename.endswith(".xz"):
                    decompressed = lzma.decompress(file_data)
                    with tarfile.open(fileobj=io.BytesIO(decompressed), mode="r:") as tar:
                        _safe_extract(tar)
                    extracted = True
                elif filename.endswith(".gz"):
                    with tarfile.open(fileobj=io.BytesIO(file_data), mode="r:gz") as tar:
                        _safe_extract(tar)
                    extracted = True
                elif filename.endswith(".tar"):
                    with tarfile.open(fileobj=io.BytesIO(file_data), mode="r:") as tar:
                        _safe_extract(tar)
                    extracted = True
                else:
                    raise RuntimeError(f"Unsupported payload format: {filename}")

        if not extracted:
            raise RuntimeError("No data.tar payload found inside .deb package")
        return installed_size


def provision_xournalpp_translations(staging_usr: str, cache_dir: str):
    """Downloads official Xournal++ source .po translations and compiles .mo catalogs into share/locale/"""
    print("[*] Provisioning Xournal++ gettext translations (share/locale)...")
    locale_base = os.path.join(staging_usr, "share", "locale")
    os.makedirs(locale_base, exist_ok=True)

    src_tar = os.path.join(cache_dir, "xournalpp-1.3.7-src.tar.gz")
    if not os.path.exists(src_tar):
        src_url = "https://github.com/xournalpp/xournalpp/archive/refs/tags/v1.3.7.tar.gz"
        print(f"[*] Downloading Xournal++ source translation catalog from {src_url}...")
        try:
            req = urllib.request.Request(src_url, headers={"User-Agent": "xopp-builder"})
            with urllib.request.urlopen(req, timeout=60) as resp:
                with open(src_tar, "wb") as f:
                    f.write(resp.read())
        except Exception as e:
            print(f"[!] Warning: Could not download xournalpp source translations: {e}")
            return

    try:
        with tarfile.open(src_tar, "r:gz") as tar:
            for member in tar.getmembers():
                if "/po/" in member.name and member.name.endswith(".po"):
                    po_name = os.path.basename(member.name)
                    lang = po_name[:-3]
                    extracted_po = tar.extractfile(member)
                    if extracted_po:
                        po_content = extracted_po.read()
                        target_langs = [lang]
                        if "_" not in lang:
                            target_langs.append(f"{lang}_{lang.upper()}")
                        elif lang == "zh_CN":
                            target_langs.append("zh")
                        elif lang == "no":
                            target_langs.extend(["nb_NO", "nn_NO"])
                        elif lang == "uk_UA":
                            target_langs.append("uk")

                        for tlang in target_langs:
                            mo_dir = os.path.join(locale_base, tlang, "LC_MESSAGES")
                            os.makedirs(mo_dir, exist_ok=True)
                            mo_path = os.path.join(mo_dir, "xournalpp.mo")

                            compiled = False
                            if shutil.which("msgfmt"):
                                temp_po = os.path.join(mo_dir, "temp.po")
                                with open(temp_po, "wb") as f:
                                    f.write(po_content)
                                res = subprocess.run(
                                    ["msgfmt", "-o", mo_path, temp_po],
                                    stdout=subprocess.DEVNULL,
                                    stderr=subprocess.DEVNULL,
                                ).returncode
                                if os.path.exists(temp_po):
                                    os.remove(temp_po)
                                if res == 0 and os.path.exists(mo_path) and os.path.getsize(mo_path) > 0:
                                    compiled = True

                            if not compiled:
                                try:
                                    lines = po_content.decode("utf-8", errors="ignore").splitlines()
                                    entries = {}
                                    msgid = ""
                                    msgstr = ""
                                    state = None
                                    for l in lines:
                                        l_str = l.strip()
                                        if l_str.startswith("msgid "):
                                            if state == "msgstr" and msgid:
                                                entries[msgid] = msgstr
                                            msgid = l_str[6:].strip('"')
                                            msgstr = ""
                                            state = "msgid"
                                        elif l_str.startswith("msgstr "):
                                            msgstr = l_str[7:].strip('"')
                                            state = "msgstr"
                                        elif l_str.startswith('"') and l_str.endswith('"'):
                                            val = l_str[1:-1]
                                            if state == "msgid":
                                                msgid += val
                                            elif state == "msgstr":
                                                msgstr += val
                                    if state == "msgstr" and msgid:
                                        entries[msgid] = msgstr

                                    import struct
                                    keys = sorted(entries.keys())
                                    offsets = []
                                    ids = b""
                                    strs = b""
                                    for k in keys:
                                        v = entries[k]
                                        kb = k.encode("utf-8") + b"\x00"
                                        vb = v.encode("utf-8") + b"\x00"
                                        offsets.append((len(kb) - 1, len(ids), len(vb) - 1, len(strs)))
                                        ids += kb
                                        strs += vb
                                    keystart = 7 * 4 + 16 * len(keys)
                                    valuestart = keystart + len(ids)
                                    koffsets = [(l1, o1 + keystart) for l1, o1, _, _ in offsets]
                                    voffsets = [(l2, o2 + valuestart) for _, _, l2, o2 in offsets]
                                    with open(mo_path, "wb") as f:
                                        f.write(struct.pack("<IIIIIII", 0x950412de, 0, len(keys), 7 * 4, 7 * 4 + 8 * len(keys), 0, 0))
                                        for l, o in koffsets:
                                            f.write(struct.pack("<II", l, o))
                                        for l, o in voffsets:
                                            f.write(struct.pack("<II", l, o))
                                        f.write(ids)
                                        f.write(strs)
                                except Exception:
                                    pass

        print("[*] Successfully provisioned Xournal++ translations in share/locale/")
    except Exception as e:
        print(f"[!] Warning: Failed extracting/compiling translations: {e}")


REPO_MIRRORS = {
    "main": [
        "https://packages.termux.dev/apt/termux-main/",
        "https://mirror.mwt.me/termux/main/",
        "https://grimler.se/termux/termux-main/"
    ],
    "x11": [
        "https://packages.termux.dev/apt/termux-x11/",
        "https://mirror.mwt.me/termux/x11/",
        "https://grimler.se/termux/termux-x11/"
    ]
}


class RepositoryIndex:
    def __init__(self, repo_mirrors: Dict[str, List[str]]):
        self.repo_mirrors = repo_mirrors
        self.packages: Dict[str, dict] = {}

    def load_index(self, repo_key: str, dist_name: str, termux_arch: str, keyring_path: str = None):
        mirrors = self.repo_mirrors.get(repo_key, [])
        if not mirrors:
            raise ValueError(f"No mirrors configured for repository '{repo_key}'")

        inrelease_data = None
        used_mirror = None
        last_error = None

        for mirror in mirrors:
            inrelease_url = f"{mirror.rstrip('/')}/dists/{dist_name}/InRelease"
            print(f"[*] Fetching and verifying repository: {repo_key} ({inrelease_url})...")
            try:
                req = urllib.request.Request(inrelease_url, headers={"User-Agent": "xopp-builder"})
                with urllib.request.urlopen(req, timeout=30) as resp:
                    inrelease_data = resp.read()
                    used_mirror = mirror
                    break
            except Exception as e:
                last_error = e
                print(f"[!] Warning: Failed fetching InRelease from {inrelease_url} ({e}), trying next mirror...")

        if not inrelease_data or not used_mirror:
            raise RuntimeError(f"Failed to fetch InRelease for {repo_key} from all mirrors! Last error: {last_error}")

        # 1. Cryptographic GPG signature verification using Linux gpgv
        if keyring_path and os.path.exists(keyring_path) and shutil.which("gpgv"):
            with tempfile.NamedTemporaryFile("wb", delete=False) as tf:
                tf.write(inrelease_data)
                temp_inrelease = tf.name
            try:
                res = subprocess.run(
                    ["gpgv", "--keyring", os.path.abspath(keyring_path), temp_inrelease],
                    capture_output=True, text=True
                )
                if res.returncode != 0:
                    raise RuntimeError(f"GPG signature verification failed for {repo_key} InRelease:\n{res.stderr}")
                print(f"[✔] GPG signature verified successfully for {repo_key} InRelease.")
            finally:
                if os.path.exists(temp_inrelease):
                    os.unlink(temp_inrelease)
        else:
            raise RuntimeError(f"GPG verification aborted: gpgv not found or keyring missing at {keyring_path}!")

        # 2. Extract SHA256 of Packages.gz from InRelease
        inrelease_text = inrelease_data.decode("utf-8", errors="ignore")
        expected_pkg_sha256 = None
        target_subpath = f"main/binary-{termux_arch}/Packages.gz"
        sha256_active = False
        for line in inrelease_text.splitlines():
            if line.startswith("SHA256:"):
                sha256_active = True
                continue
            elif sha256_active and line.startswith(" "):
                parts = line.strip().split()
                if len(parts) == 3 and parts[2] == target_subpath:
                    expected_pkg_sha256 = parts[0]
                    break
            elif sha256_active and not line.startswith(" "):
                sha256_active = False

        pkg_gz_url = f"{used_mirror.rstrip('/')}/dists/{dist_name}/main/binary-{termux_arch}/Packages.gz"
        print(f"[*] Downloading Packages.gz from {pkg_gz_url}...")
        req = urllib.request.Request(pkg_gz_url, headers={"User-Agent": "xopp-builder"})
        with urllib.request.urlopen(req, timeout=30) as resp:
            pkg_gz_data = resp.read()

        if not expected_pkg_sha256:
            raise RuntimeError(f"Missing expected SHA-256 for Packages.gz in InRelease for {repo_key}; refusing unverified index.")
        actual_sha = hashlib.sha256(pkg_gz_data).hexdigest()
        if actual_sha != expected_pkg_sha256:
            raise RuntimeError(f"SHA-256 mismatch for Packages.gz from {repo_key}! Expected {expected_pkg_sha256}, got {actual_sha}")
        print(f"[✔] Packages.gz SHA-256 verified for {repo_key}.")

        data = gzip.decompress(pkg_gz_data).decode("utf-8", errors="ignore")

        current_pkg = {}
        for line in data.splitlines():
            if not line.strip():
                if "Package" in current_pkg:
                    pkg_name = current_pkg["Package"]
                    current_pkg["_repo_base"] = used_mirror
                    current_pkg["_repo"] = repo_key
                    self.packages[pkg_name] = current_pkg
                current_pkg = {}
                continue
            if ": " in line:
                key, val = line.split(": ", 1)
                current_pkg[key] = val

    def resolve_dependencies(self, seeds: List[str]) -> Set[str]:
        resolved: Set[str] = set()
        queue = list(seeds)

        while queue:
            pkg_name = queue.pop(0)
            if pkg_name in resolved:
                continue

            pkg_lookup = pkg_name.split("|")[0].strip().split(":")[0].strip()
            
            if pkg_lookup not in self.packages:
                print(f"[!] Warning: Package '{pkg_lookup}' not found in indexes (may be virtual or system-provided).")
                resolved.add(pkg_lookup)
                continue

            resolved.add(pkg_lookup)
            pkg_meta = self.packages[pkg_lookup]
            raw_deps = pkg_meta.get("Depends", "")

            if raw_deps:
                dep_items = [re.sub(r"\(.*?\)", "", d).strip() for d in raw_deps.split(",")]
                for dep in dep_items:
                    clean_dep = dep.split("|")[0].strip().split(":")[0].strip()
                    if clean_dep and clean_dep not in resolved:
                        queue.append(clean_dep)

        return resolved


def find_ndk_clang(clang_target: str) -> str:
    candidates = [
        os.environ.get("ANDROID_NDK_HOME"),
        os.environ.get("ANDROID_NDK_ROOT"),
    ]
    sdk_roots = [os.environ.get("ANDROID_SDK_ROOT"), os.environ.get("ANDROID_HOME")]
    local_props = os.path.join(os.path.dirname(__file__), "..", "local.properties")
    if os.path.exists(local_props):
        with open(local_props) as f:
            for line in f:
                if line.startswith("sdk.dir="):
                    sdk_roots.append(line.strip().split("=", 1)[1].replace("\\:", ":").replace("\\\\", "/"))
                elif line.startswith("ndk.dir="):
                    candidates.append(line.strip().split("=", 1)[1].replace("\\:", ":").replace("\\\\", "/"))

    for sdk in sdk_roots:
        if sdk and os.path.exists(os.path.join(sdk, "ndk")):
            for ver in ["27.3.13750724", "27.0.12077973", "27.1.12297006", "27.2.12479018", "28.0.13004108", "25.1.8937393", "25.2.9519653", "26.1.10909125"]:
                candidates.append(os.path.join(sdk, "ndk", ver))
            try:
                for entry in sorted(os.listdir(os.path.join(sdk, "ndk")), reverse=True):
                    candidates.append(os.path.join(sdk, "ndk", entry))
            except OSError:
                pass

    for cand in candidates:
        if cand and os.path.exists(cand):
            clang = os.path.join(cand, "toolchains", "llvm", "prebuilt", "linux-x86_64", "bin", clang_target)
            if os.path.exists(clang):
                return clang

    which_clang = shutil.which(clang_target)
    if which_clang:
        return which_clang

    return ""


def ensure_keyring(keyring_path: str) -> str:
    if os.path.exists(keyring_path) and os.path.getsize(keyring_path) > 0:
        return keyring_path
    raise RuntimeError(
        f"Trusted Termux archive keyring not found at {keyring_path}!\n"
        f"Ensure scripts/keys/termux-archive-keyring.gpg is tracked and present."
    )


def download_deb_secure(mirror_bases: List[str], rel_filename: str, expected_sha: str, cached_path: str, pkg_name: str, version: str = "") -> bytes:
    if os.path.exists(cached_path):
        with open(cached_path, "rb") as f:
            deb_bytes = f.read()
        if expected_sha:
            actual_sha = hashlib.sha256(deb_bytes).hexdigest()
            if actual_sha == expected_sha:
                print(f" -> [Cache Hit Verified] {pkg_name} ({version})")
                return deb_bytes
            else:
                print(f"[!] Cached deb checksum mismatch for {pkg_name}, redownloading...")
        else:
            print(f"[!] Missing expected SHA-256 for cached {pkg_name}; refusing unverified cache reuse and redownloading...")

    deb_bytes = None
    last_err = None
    for mirror in mirror_bases:
        full_url = mirror.rstrip("/") + "/" + rel_filename.lstrip("/")
        print(f" -> [Download] {pkg_name} ({version}) from {full_url}")
        try:
            req = urllib.request.Request(full_url, headers={"User-Agent": "xopp-builder"})
            with urllib.request.urlopen(req, timeout=45) as resp:
                deb_bytes = resp.read()
                if deb_bytes:
                    break
        except Exception as e:
            last_err = e
            print(f"[!] Mirror download failed from {full_url} ({e}), trying next mirror...")

    if deb_bytes is None:
        raise RuntimeError(f"Failed to download package '{pkg_name}' ({version}) from all available mirrors. Last error: {last_err}")

    if expected_sha:
        actual_sha = hashlib.sha256(deb_bytes).hexdigest()
        if actual_sha != expected_sha:
            raise RuntimeError(
                f"SECURITY ALERT: Cryptographic checksum mismatch for package '{pkg_name}'!\n"
                f"  Expected SHA-256: {expected_sha}\n"
                f"  Actual SHA-256:   {actual_sha}\n"
                f"Aborting build to prevent supply chain tampering."
            )

    os.makedirs(os.path.dirname(os.path.abspath(cached_path)), exist_ok=True)
    with open(cached_path, "wb") as f:
        f.write(deb_bytes)
    return deb_bytes


def update_lockfile(lockfile_path: str, termux_arch: str, resolved_pkgs: Dict[str, dict]) -> dict:
    lock_data = {"lock_version": 2, "updated_at": "", "packages": {}}
    if os.path.exists(lockfile_path):
        try:
            with open(lockfile_path, "r", encoding="utf-8") as f:
                lock_data = json.load(f)
        except Exception as e:
            print(f"[!] Warning reading existing lockfile: {e}. Reinitializing.")

    lock_data["lock_version"] = 2
    lock_data["updated_at"] = datetime.datetime.now(datetime.timezone.utc).isoformat()
    if "packages" not in lock_data:
        lock_data["packages"] = {}

    old_pkgs = lock_data["packages"].get(termux_arch, {})
    new_pkgs = {}
    for pkg_name in sorted(resolved_pkgs.keys()):
        meta = resolved_pkgs[pkg_name]
        new_pkgs[pkg_name] = {
            "repo": meta.get("_repo", "main")
        }

    added = set(new_pkgs.keys()) - set(old_pkgs.keys())
    removed = set(old_pkgs.keys()) - set(new_pkgs.keys())

    print(f"==================================================")
    print(f"[*] Lockfile Update Summary for [{termux_arch}]")
    print(f"[*] Total manifest packages : {len(new_pkgs)}")
    if added:
        print(f"[+] Added ({len(added)}): {', '.join(sorted(added))}")
    if removed:
        print(f"[-] Removed ({len(removed)}): {', '.join(sorted(removed))}")
    if not added and not removed:
        print(f"[=] All packages up-to-date with upstream repository.")
    print(f"==================================================")

    lock_data["packages"][termux_arch] = new_pkgs
    os.makedirs(os.path.dirname(os.path.abspath(lockfile_path)), exist_ok=True)
    with open(lockfile_path, "w", encoding="utf-8") as f:
        json.dump(lock_data, f, indent=2, sort_keys=False)
    print(f"[✔] Lockfile written to {lockfile_path}")
    return lock_data


def main():
    parser = argparse.ArgumentParser(description="Build bootstrap.tar.xz for Xournal++ Android (Multi-Arch)")
    parser.add_argument("--arch", "-a", default="aarch64", help="Target architecture (aarch64, x86_64, arm, i686 / arm64-v8a, etc.)")
    parser.add_argument("--output", "-o", required=False, default=None, help="Destination path for bootstrap.tar.xz")
    parser.add_argument("--staging", default=None, help="Working staging directory")
    parser.add_argument("--cache-dir", default=None, help="Local .deb package cache directory")
    parser.add_argument("--jnilibs-dir", default=None, help="Output directory for packaged native library executables (lib*.so)")
    parser.add_argument("--lockfile", default=None, help="Path to bootstrap.lock.json lockfile")
    parser.add_argument("--update-lock", action="store_true", help="Resolve latest dependencies from upstream repos and update lockfile")
    parser.add_argument("--compile-shims", action="store_true", help="Compile native shims and helpers directly into jnilibs-dir without building the full bootstrap archive")
    args = parser.parse_args()

    arch_key = args.arch.lower().strip()
    if arch_key not in ARCH_MAPPINGS:
        print(f"[!] Error: Unsupported architecture '{args.arch}'. Supported: {list(ARCH_MAPPINGS.keys())}")
        sys.exit(1)

    if not args.output and not args.update_lock and not args.compile_shims:
        print(f"[!] Error: Destination path --output is required when building bootstrap archive.")
        sys.exit(1)

    arch_info = ARCH_MAPPINGS[arch_key]
    termux_arch = arch_info["termux"]
    clang_target = arch_info["clang"]
    abi_name = arch_info["abi"]

    scripts_dir = os.path.dirname(os.path.abspath(__file__))
    lockfile_path = args.lockfile or os.path.join(scripts_dir, "bootstrap.lock.json")


    if args.compile_shims:
        if not args.jnilibs_dir:
            print("[!] Error: --jnilibs-dir is required when using --compile-shims")
            sys.exit(1)
        ndk_clang = find_ndk_clang(clang_target)
        if not ndk_clang:
            print(f"[!] Error: NDK Clang compiler '{clang_target}' not found.")
            sys.exit(1)
        print(f"[*] Found NDK Clang: {ndk_clang}")
        target_abi_dir = os.path.join(args.jnilibs_dir, abi_name)
        os.makedirs(target_abi_dir, exist_ok=True)
        page_size_flags = "-Wl,-z,max-page-size=16384"

        # 1. Compile xopp-shim.c
        shim_c = os.path.join(scripts_dir, "xopp-shim.c")
        if os.path.exists(shim_c):
            dest_shim = os.path.join(target_abi_dir, "libxopp_shim.so")
            print(f"[*] Compiling {shim_c} -> {dest_shim} (16KB aligned)...")
            cmd = [ndk_clang, "-shared", "-fPIC", page_size_flags, "-Wl,-soname,libxopp_shim.so", "-o", dest_shim, shim_c, "-ldl"]
            ret = subprocess.run(cmd).returncode
            if ret != 0 or not os.path.exists(dest_shim):
                print(f"[!] Error compiling {shim_c}")
                sys.exit(1)
            os.chmod(dest_shim, 0o755)
            print(f"[✔] Built native shim: {dest_shim}")

        # 2. Compile aournal_audio_host.c (JNI AAudio host for :canvas)
        audio_host_c = os.path.join(scripts_dir, "aournal_audio_host.c")
        if os.path.exists(audio_host_c):
            dest_ah = os.path.join(target_abi_dir, "libaournal_audio.so")
            print(f"[*] Compiling {audio_host_c} -> {dest_ah} (16KB aligned)...")
            cmd = [
                ndk_clang, "-O2", "-Wall", "-Wextra", "-shared", "-fPIC",
                page_size_flags, "-Wl,-soname,libaournal_audio.so",
                "-o", dest_ah, audio_host_c, "-laaudio", "-llog", "-ldl", "-lm"
            ]
            ret = subprocess.run(cmd).returncode
            if ret != 0 or not os.path.exists(dest_ah):
                print(f"[!] Error compiling {audio_host_c}")
                sys.exit(1)
            os.chmod(dest_ah, 0o755)
            print(f"[✔] Built AAudio host: {dest_ah}")

        # Remove legacy stub copy in jniLibs so usr/lib/libportaudio.so.2 stays authoritative (ADR 0023)
        legacy_pa = os.path.join(target_abi_dir, "libportaudio.so")
        if os.path.exists(legacy_pa):
            os.remove(legacy_pa)

        return

    if args.update_lock:
        print(f"==================================================")
        print(f"[*] Updating Bootstrap Lockfile from Upstream")
        print(f"[*] Target Architecture : {args.arch} -> Termux [{termux_arch}], ABI [{abi_name}]")
        print(f"[*] Target Lockfile     : {lockfile_path}")
        print(f"==================================================")

        repos = {
            "main": "stable",
            "x11": "x11"
        }
        keyring_path = os.path.join(scripts_dir, "keys", "termux-archive-keyring.gpg")
        ensure_keyring(keyring_path)

        index = RepositoryIndex(REPO_MIRRORS)
        for key, dist in repos.items():
            index.load_index(key, dist, termux_arch, keyring_path)

        print(f"[*] Resolving recursive dependency graph for: {ROOT_PACKAGES}")
        all_packages = index.resolve_dependencies(ROOT_PACKAGES)
        print(f"[+] Resolved {len(all_packages)} total packages (including transitive dependencies).")

        resolved_dict = {pkg: index.packages[pkg] for pkg in all_packages if pkg in index.packages}
        lock_data = update_lockfile(lockfile_path, termux_arch, resolved_dict)

        if not args.output:
            print(f"[✔] Lockfile updated for {termux_arch}. Exiting.")
            return

        arch_lock = lock_data["packages"][termux_arch]
    else:
        # Default: Enforce locked packages and verify against official GPG repository index
        print(f"==================================================")
        print(f"[*] Building Bootstrap Archive (GPG-Verified Mode)")
        print(f"[*] Target Architecture : {args.arch} -> Termux [{termux_arch}], ABI [{abi_name}]")
        print(f"[*] Output Destination  : {args.output}")
        print(f"[*] Lockfile            : {lockfile_path}")
        print(f"==================================================")

        if not os.path.exists(lockfile_path):
            print(f"[!] Error: Lockfile not found at {lockfile_path}!")
            print(f"[!] Run 'python3 scripts/build_bootstrap.py --update-lock --arch {args.arch}' to generate it.")
            sys.exit(1)

        with open(lockfile_path, "r", encoding="utf-8") as f:
            lock_data = json.load(f)

        arch_lock = lock_data.get("packages", {}).get(termux_arch)
        if not arch_lock:
            print(f"[!] Error: Target architecture '{termux_arch}' is not in lockfile {lockfile_path}!")
            print(f"[!] Run 'python3 scripts/build_bootstrap.py --update-lock --arch {args.arch}' to lock this architecture.")
            sys.exit(1)

        # Verify root packages are present
        missing_roots = [p for p in ROOT_PACKAGES if p not in arch_lock]
        if missing_roots:
            raise RuntimeError(f"Lockfile is missing root packages: {missing_roots}! Run with --update-lock.")

        print(f"[✔] Loaded lockfile: {lockfile_path} ({len(arch_lock)} packages for {termux_arch})")

        repos = {
            "main": "stable",
            "x11": "x11"
        }
        keyring_path = os.path.join(scripts_dir, "keys", "termux-archive-keyring.gpg")
        ensure_keyring(keyring_path)

        index = RepositoryIndex(REPO_MIRRORS)
        for key, dist in repos.items():
            index.load_index(key, dist, termux_arch, keyring_path)

    staging_dir = args.staging or os.path.join("build", f"bootstrap_staging_{termux_arch}")
    cache_dir = args.cache_dir or os.path.join("build", "deb_cache", termux_arch)
    os.makedirs(cache_dir, exist_ok=True)
    os.makedirs(staging_dir, exist_ok=True)

    staging_usr = os.path.join(staging_dir, "usr")
    os.makedirs(staging_usr, exist_ok=True)

    all_packages = sorted(arch_lock.keys())
    package_metrics = {}
    for pkg_name in all_packages:
        if pkg_name not in index.packages:
            raise RuntimeError(f"Package '{pkg_name}' from lockfile was not found in verified repository indexes!")

        pkg_info = index.packages[pkg_name]
        rel_filename = pkg_info["Filename"]
        deb_filename = os.path.basename(rel_filename)
        cached_deb_path = os.path.join(cache_dir, deb_filename)
        expected_sha = pkg_info.get("SHA256", "")
        version = pkg_info.get("Version", "")
        repo_name = pkg_info.get("_repo", arch_lock[pkg_name].get("repo", "main"))
        mirrors = REPO_MIRRORS.get(repo_name, REPO_MIRRORS["main"])

        deb_bytes = download_deb_secure(
            mirror_bases=mirrors,
            rel_filename=rel_filename,
            expected_sha=expected_sha,
            cached_path=cached_deb_path,
            pkg_name=pkg_name,
            version=version
        )

        installed_size = DebExtractor.extract_data_tar(deb_bytes, staging_dir)
        package_metrics[pkg_name] = {
            "version": version,
            "sha256": expected_sha,
            "deb_size": len(deb_bytes),
            "installed_size": installed_size
        }

    # Move extracted Termux rootfs to the standard usr/ prefix
    termux_usr = os.path.join(staging_dir, "data", "data", "com.termux", "files", "usr")
    if os.path.exists(termux_usr):
        entries = [os.path.join(termux_usr, entry) for entry in os.listdir(termux_usr)]
        if entries:
            subprocess.run(["cp", "-af", "--", *entries, staging_usr], check=True)
        shutil.rmtree(os.path.join(staging_dir, "data"), ignore_errors=True)

    # Compile native helper binaries & stubs for the target architecture with 16KB max-page-size
    ndk_clang = find_ndk_clang(clang_target)
    if not ndk_clang:
        print(f"[!] Warning: NDK Clang compiler '{clang_target}' not found. Cannot compile native helper binaries.")
    else:
        print(f"[*] Found NDK Clang: {ndk_clang}")
        scripts_dir = os.path.dirname(os.path.abspath(__file__))
        page_size_flags = "-Wl,-z,max-page-size=16384"

        # 1. PortAudio AAudio Bridge Client (authoritative usr/lib/libportaudio.so.2)
        pa_bridge_c = os.path.join(scripts_dir, "portaudio_aaudio_bridge.c")
        out_pa = os.path.join(staging_usr, "lib", "libportaudio.so.2")
        if os.path.exists(pa_bridge_c):
            print("[*] Compiling libportaudio AAudio bridge client (16KB aligned)...")
            res = subprocess.run([
                ndk_clang, "-O2", "-Wall", "-Wextra", "-shared", "-fPIC",
                page_size_flags, "-Wl,-soname,libportaudio.so.2",
                "-o", out_pa, pa_bridge_c
            ]).returncode
            if res != 0 or not os.path.exists(out_pa):
                print(f"[!] Error compiling {pa_bridge_c}")
                sys.exit(1)
            shutil.copy2(out_pa, os.path.join(staging_usr, "lib", "libportaudio.so"))

        # 2. GTK Android IME Bridge Module
        ime_c = os.path.join(scripts_dir, "gtk-android-ime.c")
        out_ime = os.path.join(staging_usr, "lib", "libgtk-android-ime.so")
        gtk_mod_dir = os.path.join(staging_usr, "lib", "gtk-3.0", "modules")
        os.makedirs(gtk_mod_dir, exist_ok=True)
        if os.path.exists(ime_c):
            print("[*] Compiling GTK IME bridge module (libgtk-android-ime.so, 16KB aligned)...")
            res = subprocess.run([
                ndk_clang, "-shared", "-fPIC", page_size_flags,
                f"-I{staging_usr}/include", f"-I{staging_usr}/include/gtk-3.0",
                f"-I{staging_usr}/include/glib-2.0", f"-I{staging_usr}/lib/glib-2.0/include",
                f"-L{staging_usr}/lib", "-lgtk-3", "-lgobject-2.0", "-lglib-2.0",
                "-Wl,-soname,libgtk-android-ime.so", "-o", out_ime, ime_c, "-ldl"
            ]).returncode
            if res != 0 or not os.path.exists(out_ime):
                print(f"[!] Error compiling {ime_c}")
                sys.exit(1)
            shutil.copy2(out_ime, os.path.join(gtk_mod_dir, "libgtk-android-ime.so"))

        # 3. xopp-title-watcher Binary
        watcher_c = os.path.join(scripts_dir, "xopp-title-watcher.c")
        out_watcher = os.path.join(staging_usr, "bin", "xopp-title-watcher")
        if os.path.exists(watcher_c):
            print("[*] Compiling xopp-title-watcher binary (16KB aligned)...")
            os.makedirs(os.path.join(staging_usr, "bin"), exist_ok=True)
            res = subprocess.run([
                ndk_clang, "-O2", page_size_flags,
                f"-I{staging_usr}/include", f"-L{staging_usr}/lib", "-lX11",
                "-o", out_watcher, watcher_c
            ]).returncode
            if res != 0 or not os.path.exists(out_watcher):
                print(f"[!] Error compiling {watcher_c}")
                sys.exit(1)
            os.chmod(out_watcher, 0o755)

        # 4. xopp-wallpaper Binary
        wallpaper_c = os.path.join(scripts_dir, "xopp-wallpaper.c")
        out_wallpaper = os.path.join(staging_usr, "bin", "xopp-wallpaper")
        if os.path.exists(wallpaper_c):
            print("[*] Compiling xopp-wallpaper binary (16KB aligned)...")
            os.makedirs(os.path.join(staging_usr, "bin"), exist_ok=True)
            res = subprocess.run([
                ndk_clang, "-O2", page_size_flags,
                f"-I{staging_usr}/include", f"-L{staging_usr}/lib", "-lX11",
                "-o", out_wallpaper, wallpaper_c
            ]).returncode
            if res != 0 or not os.path.exists(out_wallpaper):
                print(f"[!] Error compiling {wallpaper_c}")
                sys.exit(1)
            os.chmod(out_wallpaper, 0o755)

        # 5. Lightweight /proc/self/exe translation shim (LD_PRELOAD)
        shim_c = os.path.join(scripts_dir, "xopp-shim.c")
        out_shim = os.path.join(staging_usr, "lib", "libxopp-shim.so")
        if os.path.exists(shim_c):
            print("[*] Compiling xopp-shim library (libxopp-shim.so, 16KB aligned)...")
            res = subprocess.run([
                ndk_clang, "-shared", "-fPIC", page_size_flags,
                "-Wl,-soname,libxopp_shim.so", "-o", out_shim, shim_c, "-ldl"
            ]).returncode
            if res != 0 or not os.path.exists(out_shim):
                print(f"[!] Error compiling {shim_c}")
                sys.exit(1)

    # Clean unneeded headers, docs, and static archives to keep payload lean
    print("[*] Stripping documentation, headers, and static archives...")
    for root, dirs, files in os.walk(staging_usr, topdown=False):
        for name in files:
            if name.endswith(".a") or name.endswith(".la"):
                try:
                    os.remove(os.path.join(root, name))
                except OSError:
                    pass
        if os.path.basename(root) in ["man", "doc", "include", "gtk-doc"]:
            shutil.rmtree(root, ignore_errors=True)

    # Patch libxcb.so socket path
    libxcb_path = os.path.join(staging_usr, "lib", "libxcb.so")
    if os.path.exists(libxcb_path):
        with open(libxcb_path, "rb") as f:
            xcb_data = f.read()
        old_str = b"/data/data/com.termux/files/usr/tmp/.X11-unix/X\x00"
        new_str = b"/data/local/tmp/.X11-unix/X\x00".ljust(len(old_str), b"\x00")
        if old_str in xcb_data:
            xcb_data = xcb_data.replace(old_str, new_str)
            with open(libxcb_path, "wb") as f:
                f.write(xcb_data)

    # Generate font config and skeleton paths
    os.makedirs(os.path.join(staging_usr, "etc", "fonts"), exist_ok=True)
    os.makedirs(os.path.join(staging_usr, "tmp"), exist_ok=True)
    os.makedirs(os.path.join(staging_usr, "var", "cache", "fontconfig"), exist_ok=True)
    os.makedirs(os.path.join(staging_usr, "var", "data"), exist_ok=True)

    fonts_conf_path = os.path.join(staging_usr, "etc", "fonts", "fonts.conf")
    with open(fonts_conf_path, "w") as f:
        f.write("""<?xml version="1.0"?>
<!DOCTYPE fontconfig SYSTEM "urn:fontconfig:fonts.dtd">
<fontconfig>
    <dir>/system/fonts</dir>
    <dir prefix="xdg">fonts</dir>
    <dir prefix="default">share/fonts</dir>
    <cachedir prefix="xdg">fontconfig</cachedir>
</fontconfig>
""")

    # Pre-compile GSettings schemas if glib-compile-schemas is available on the host
    schemas_dir = os.path.join(staging_usr, "share", "glib-2.0", "schemas")
    if os.path.exists(schemas_dir):
        print("[*] Pre-compiling GSettings schemas...")
        subprocess.run(
            ["glib-compile-schemas", schemas_dir],
            stdout=subprocess.DEVNULL,
            stderr=subprocess.DEVNULL,
        )

    # Pre-compile shared-mime-info database so GTK MIME-based file filters match .xopp/.xoj/.xopt/.pdf
    mime_dir = os.path.join(staging_usr, "share", "mime")
    mime_packages_dir = os.path.join(mime_dir, "packages")
    if os.path.exists(mime_packages_dir):
        update_mime_bin = shutil.which("update-mime-database")
        if update_mime_bin:
            print("[*] Pre-compiling shared-mime-info database...")
            res = subprocess.run(
                [update_mime_bin, mime_dir],
                capture_output=True,
                text=True,
            )
            if res.returncode != 0:
                print(f"[!] Warning: update-mime-database exited with code {res.returncode}: {res.stderr.strip()}")
            elif not os.path.exists(os.path.join(mime_dir, "mime.cache")):
                print("[!] Warning: update-mime-database completed but mime.cache was not created")
        else:
            print("[!] Warning: host update-mime-database not found; MIME-based GTK file filters may hide files")

    # Patch Xournal++ mainmenubar.xml with <Ctrl>comma shortcut and _Preferences mnemonic
    menu_path = os.path.join(staging_usr, "share", "xournalpp", "ui", "mainmenubar.xml")
    if os.path.exists(menu_path):
        print("[*] Patching mainmenubar.xml with preferences shortcut...")
        with open(menu_path, "r", encoding="utf-8") as f:
            menu_data = f.read()
        target_block = """    <item>
     <attribute name="label" translatable="yes">Preferences</attribute>
     <attribute name="action">app.preferences</attribute>
     <attribute name="hidden-when">macos-menubar</attribute>
    </item>"""
        replacement_block = """    <item>
     <attribute name="label" translatable="yes">_Preferences</attribute>
     <attribute name="action">app.preferences</attribute>
     <attribute name="accel">&lt;Ctrl&gt;comma</attribute>
     <attribute name="hidden-when">macos-menubar</attribute>
    </item>"""
        if target_block in menu_data:
            menu_data = menu_data.replace(target_block, replacement_block)
            with open(menu_path, "w", encoding="utf-8") as f:
                f.write(menu_data)

    # Provision Xournal++ official gettext translation catalogs (share/locale)
    provision_xournalpp_translations(staging_usr, cache_dir)

    if args.jnilibs_dir:
        target_abi_dir = os.path.join(args.jnilibs_dir, abi_name)
        os.makedirs(target_abi_dir, exist_ok=True)
        # Export executables with lib*.so naming convention so Android extracts them into nativeLibraryDir
        bin_mappings = [
            ("xournalpp", "libxournalpp.so"),
            ("openbox", "libopenbox.so"),
            ("xopp-title-watcher", "libxopp_title_watcher.so"),
            ("xopp-wallpaper", "libxopp_wallpaper.so"),
            ("gdk-pixbuf-query-loaders", "libgdk_pixbuf_query_loaders.so"),
            ("glib-compile-schemas", "libglib_compile_schemas.so"),
            ("xdotool", "libxdotool.so"),
            ("gtk3-demo", "libgtk3_demo.so")
        ]
        for bin_name, so_name in bin_mappings:
            src_bin = os.path.join(staging_usr, "bin", bin_name)
            if not os.path.exists(src_bin):
                print(f"[!] Error: Required binary '{bin_name}' not found in {staging_usr}/bin")
                sys.exit(1)
            dest_so = os.path.join(target_abi_dir, so_name)
            shutil.copy2(src_bin, dest_so)
            os.chmod(dest_so, 0o755)
            print(f"[*] Exported native executable: {bin_name} -> {dest_so}")

        src_ime = os.path.join(staging_usr, "lib", "libgtk-android-ime.so")
        if not os.path.exists(src_ime):
            print(f"[!] Error: Required module libgtk-android-ime.so not found")
            sys.exit(1)
        dest_ime = os.path.join(target_abi_dir, "libgtk-android-ime.so")
        shutil.copy2(src_ime, dest_ime)
        os.chmod(dest_ime, 0o755)
        print(f"[*] Exported native module: libgtk-android-ime.so -> {dest_ime}")

        src_shim = os.path.join(staging_usr, "lib", "libxopp-shim.so")
        if not os.path.exists(src_shim):
            print(f"[!] Error: Required module libxopp-shim.so not found")
            sys.exit(1)
        dest_shim = os.path.join(target_abi_dir, "libxopp_shim.so")
        shutil.copy2(src_shim, dest_shim)
        os.chmod(dest_shim, 0o755)
        print(f"[*] Exported native shim: libxopp-shim.so -> {dest_shim}")

    print(f"[*] Packaging final archive to {args.output}...")
    out_dir = os.path.dirname(os.path.abspath(args.output))
    os.makedirs(out_dir, exist_ok=True)
    with open(args.output, "wb") as out_f:
        tar_proc = subprocess.Popen(["tar", "-cf", "-", "-C", staging_dir, "usr"], stdout=subprocess.PIPE)
        xz_proc = subprocess.Popen(["xz", "-T0"], stdin=tar_proc.stdout, stdout=out_f)
        if tar_proc.stdout:
            tar_proc.stdout.close()
        xz_rc = xz_proc.wait()
        tar_rc = tar_proc.wait()
    if tar_rc != 0 or xz_rc != 0:
        raise RuntimeError(f"Failed to package bootstrap archive (tar={tar_rc}, xz={xz_rc})")

    # Generate bootstrap_manifest.json with package versions, uncompressed size, and SHA256
    print(f"[*] Computing bootstrap manifest metrics...")
    uncompressed_bytes = 0
    for root, dirs, files in os.walk(staging_usr):
        for name in files:
            fp = os.path.join(root, name)
            if not os.path.islink(fp):
                uncompressed_bytes += os.path.getsize(fp)

    compressed_bytes = os.path.getsize(args.output)
    with open(args.output, "rb") as f:
        archive_sha256 = hashlib.sha256(f.read()).hexdigest()

    manifest_packages = {}
    for pkg in sorted(all_packages):
        metrics = package_metrics.get(pkg, {})
        manifest_packages[pkg] = {
            "version": metrics.get("version", ""),
            "sha256": metrics.get("sha256", ""),
            "installed_size": metrics.get("installed_size", 0),
            "deb_size": metrics.get("deb_size", 0)
        }

    manifest_data = {
        "manifest_version": 1,
        "arch": termux_arch,
        "abi": abi_name,
        "bootstrap_series": "bootstrap-v1",
        "archive_compressed_bytes": compressed_bytes,
        "archive_uncompressed_bytes": uncompressed_bytes,
        "archive_sha256": archive_sha256,
        "generated_at": datetime.datetime.now(datetime.timezone.utc).isoformat(),
        "packages": manifest_packages
    }

    manifest_path = os.path.join(out_dir, "bootstrap_manifest.json")
    with open(manifest_path, "w", encoding="utf-8") as f:
        json.dump(manifest_data, f, indent=2)
    print(f"[✔] Generated bootstrap manifest: {manifest_path} ({len(manifest_packages)} packages, {uncompressed_bytes} uncompressed bytes)")

    print(f"[✔] Bootstrap packaging complete for {termux_arch} ({abi_name}).")


if __name__ == "__main__":
    main()
