#!/usr/bin/env bash
# Publish the repository's wiki/ pages to the GitHub Wiki, or check that they match it.
#
# GitHub only creates the wiki git repository once somebody creates the first page in the web
# UI (Repository → Wiki → "Create the first page"). Until then this script refuses with that
# instruction; afterwards it clones the wiki, copies the pages, rewrites the intra-wiki links
# (GitHub wiki URLs omit the .md suffix) and pushes.
#
#   tools/publish-wiki.sh [message]     publish
#   tools/publish-wiki.sh --check       fail when the published wiki differs from wiki/
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
REMOTE="$(git -C "$ROOT" remote get-url origin)"
OWNER_REPO="$(sed -E 's#.*github\.com[:/](.*)\.git#\1#' <<<"$REMOTE")"
WIKI_HTTPS="https://github.com/${OWNER_REPO}.wiki.git"
CHECK=0
if [[ "${1:-}" == "--check" ]]; then
    CHECK=1
    shift
fi
# A check runs in CI, where no SSH key exists; publishing keeps the SSH remote by default.
if [[ "$CHECK" -eq 1 ]]; then
    WIKI_REMOTE="${WIKI_REMOTE:-$WIKI_HTTPS}"
else
    WIKI_REMOTE="${WIKI_REMOTE:-git@github.com:${OWNER_REPO}.wiki.git}"
fi
WORKDIR="${WIKI_WORKDIR:-/tmp/wathe-utils-wiki}"
MESSAGE="${1:-Sync the wiki}"

echo "wiki remote: $WIKI_REMOTE"

# One run at a time: two clones into the same work directory made git abort with a refs error.
exec 9>"${WIKI_WORKDIR:-/tmp/wathe-utils-wiki}.lock"
if ! flock -w 120 9; then
    echo "another publish-wiki run is still working; try again when it finishes" >&2
    exit 1
fi

if ! git ls-remote "$WIKI_REMOTE" >/dev/null 2>&1; then
    cat >&2 <<'EOF'
The wiki repository does not exist yet.

Open the repository on GitHub, go to the Wiki tab and click "Create the first page"
(any title and content), then run this script again. GitHub has no API to create it.
EOF
    exit 1
fi

rm -rf "$WORKDIR"
git clone --quiet "$WIKI_REMOTE" "$WORKDIR"

# Copy the pages, then rewrite the links between them: the repository renders wiki/Home.md,
# while the wiki serves /wiki/Home. Links into the repository point outside the wiki either way.
for page in "$ROOT"/wiki/*.md; do
    name="$(basename "$page")"
    sed -E \
        -e 's/\]\(([A-Za-z0-9_-]+)\.md\)/](\1)/g' \
        -e "s#\]\(\.\./([^\")]+)\)#](https://github.com/${OWNER_REPO}/blob/main/\1)#g" \
        "$page" > "$WORKDIR/$name"
done

# Images live beside the pages on the wiki, so a relative link works in both renderings; the
# whole tree has to travel or the published pages show broken images.
if [[ -d "$ROOT/wiki/images" ]]; then
    rm -rf "$WORKDIR/images"
    cp -R "$ROOT/wiki/images" "$WORKDIR/images"
fi

cd "$WORKDIR"
git add -A
if git diff --cached --quiet; then
    echo "the wiki is already up to date"
    exit 0
fi
if [[ "$CHECK" -eq 1 ]]; then
    echo "the published wiki differs from wiki/:" >&2
    git diff --cached --stat >&2
    echo "run tools/publish-wiki.sh \"<message>\" to publish" >&2
    exit 1
fi
git -c user.name="$(git -C "$ROOT" config user.name)" \
    -c user.email="$(git -C "$ROOT" config user.email)" \
    commit --quiet -m "$MESSAGE"
git push --quiet origin HEAD
echo "pushed $(ls -1 ./*.md | wc -l) page(s)"
