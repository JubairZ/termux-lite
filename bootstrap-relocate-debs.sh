#!@PREFIX@/bin/sh
# Rewrite Termux repository packages from the upstream com.termux prefix to
# this app's package prefix before apt passes them to dpkg. The replacement is
# the same length, so ELF binaries keep all of their internal offsets.
set -eu
LC_ALL=C
export LC_ALL

old_package='@OLD_PACKAGE@'
new_package='@PACKAGE@'
old_pattern=$(printf '%s\n' "$old_package" | sed 's/[.]/\\./g')
prefix='@PREFIX@'
tmp="${TMPDIR:-$prefix/tmp}/relocate-debs.$$"

cleanup() { rm -rf "$tmp"; }
trap cleanup EXIT HUP INT TERM
mkdir -p "$tmp"

while IFS= read -r deb; do
    [ -n "$deb" ] || continue
    [ -f "$deb" ] || continue
    dir="$tmp/package"
    rm -rf "$dir"
    mkdir -p "$dir"
    if ! dpkg-deb -R "$deb" "$dir"; then
        echo "termux-relocate-debs: failed to unpack $deb" >&2
        exit 1
    fi
    if [ -d "$dir/data/data/$old_package" ]; then
        mv "$dir/data/data/$old_package" "$dir/data/data/$new_package"
    fi

    # Termux packages carry 0700 maintainer scripts, but dpkg-deb -b only
    # accepts maintainer scripts that are readable and executable.
    for script in preinst postinst prerm postrm config; do
        if [ -f "$dir/DEBIAN/$script" ]; then
            chmod 0755 "$dir/DEBIAN/$script"
        fi
    done

    # Update paths in maintainer scripts, metadata and package files. Only
    # rewrite files that actually mention the old package name so large
    # packages are not copied file by file.
    matches="$tmp/matches"
    find "$dir" -type f -exec grep -Fla "$old_package" {} + > "$matches" || true
    while IFS= read -r file; do
        [ -n "$file" ] || continue
        sed -i "s/$old_pattern/$new_package/g" "$file"
    done < "$matches"

    # Update absolute symlink targets as well.
    find "$dir" -type l | while IFS= read -r link; do
        target=$(readlink "$link")
        case "$target" in
            *"$old_package"*)
                target=$(printf '%s\n' "$target" | sed "s/$old_pattern/$new_package/g")
                ln -sfn "$target" "$link"
                ;;
        esac
    done

    out="$deb.relocated"
    rm -f "$out"
    if ! dpkg-deb --root-owner-group -Zgzip -z1 -b "$dir" "$out"; then
        echo "termux-relocate-debs: failed to rebuild $deb" >&2
        exit 1
    fi
    mv -f "$out" "$deb"
done
