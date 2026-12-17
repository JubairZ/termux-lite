#!/usr/bin/env python3
"""Relocate the Termux bootstrap prefix to this app's package name.

The bootstrap binaries and scripts embed the path /data/data/com.termux/files.
Android stores an app's private files under /data/data/<package>/files, so the
bootstrap needs a same-length package name to keep every ELF offset intact.
Installed Termux repository packages still carry the old prefix; an apt hook
rewrites each downloaded .deb before dpkg unpacks it.
"""

import pathlib
import sys
import zipfile

OLD_PACKAGE = b"com.termux"
HERE = pathlib.Path(__file__).resolve().parent
HELPER = "bin/termux-relocate-debs"
APT_HOOK = "etc/apt/apt.conf.d/99-termux-relocate-debs"


def add_entry(archive, name, data):
    info = zipfile.ZipInfo(name)
    info.create_system = 3
    info.external_attr = 0o100755 << 16
    archive.writestr(info, data, compress_type=zipfile.ZIP_DEFLATED, compresslevel=9)


def main():
    if len(sys.argv) != 4:
        raise SystemExit("usage: patch-bootstrap.py <input.zip> <output.zip> <package>")
    source, output, package = sys.argv[1], sys.argv[2], sys.argv[3]
    new_package = package.encode("ascii")
    if len(new_package) != len(OLD_PACKAGE):
        raise SystemExit(
            "package name must be %d bytes long for binary-safe bootstrap relocation, got %r (%d)"
            % (len(OLD_PACKAGE), package, len(new_package))
        )
    prefix = b"/data/data/" + new_package + b"/files/usr"
    replacements = 0
    with zipfile.ZipFile(source) as archive, zipfile.ZipFile(
        output, "w", compression=zipfile.ZIP_DEFLATED, compresslevel=9
    ) as patched:
        for info in archive.infolist():
            data = archive.read(info)
            if not info.is_dir():
                count = data.count(OLD_PACKAGE)
                if count:
                    replacements += count
                    data = data.replace(OLD_PACKAGE, new_package)
            patched.writestr(info, data)
        if not replacements:
            raise SystemExit("no references to %s found in %s" % (OLD_PACKAGE.decode(), source))
        if HELPER in archive.namelist() or APT_HOOK in archive.namelist():
            raise SystemExit("bootstrap already contains relocation entries")
        template = (HERE / "bootstrap-relocate-debs.sh").read_text(encoding="utf-8")
        helper = (
            template.replace("@PREFIX@", prefix.decode())
            .replace("@OLD_PACKAGE@", OLD_PACKAGE.decode())
            .replace("@PACKAGE@", package)
            .encode("ascii")
        )
        add_entry(patched, HELPER, helper)
        hook = (
            "# Rewrite Termux repository packages to this app's prefix before dpkg.\n"
            'DPkg::Pre-Install-Pkgs { "%s/%s"; };\n' % (prefix.decode(), HELPER)
        ).encode("ascii")
        add_entry(patched, APT_HOOK, hook)

    with zipfile.ZipFile(output) as check:
        leftover = sum(
            1
            for info in check.infolist()
            if not info.is_dir()
            and info.filename != HELPER
            and OLD_PACKAGE in check.read(info)
        )
        if leftover:
            raise SystemExit("bootstrap still contains %d old-prefix files" % leftover)
        if OLD_PACKAGE not in check.read(HELPER):
            raise SystemExit("relocation helper lost its old package name")
        if prefix not in check.read(HELPER) or prefix not in check.read(APT_HOOK):
            raise SystemExit("relocation helper not pointed at the new prefix")
    print(
        "Relocated %d bootstrap references to %s and added the package relocation hook"
        % (replacements, package)
    )


if __name__ == "__main__":
    main()
