#!/bin/sh
set -eu

MANIFEST='.migration-baselines/sha256'
MIGRATION_DIR='backend/src/main/resources/db/changelog/changes'

ORIGINAL_BASELINE="9cb14f339b23f669c3847290d66f821a6b7983dc366d62bedcff780d2ab3d16f  $MIGRATION_DIR/001-tenant-identity-foundation.yaml"
if ! awk -v baseline="$ORIGINAL_BASELINE" '$0 == baseline { found = 1 } END { exit !found }' "$MANIFEST"; then
    echo "The approved migration 001 checksum is missing or inconsistent" >&2
    exit 1
fi

for number in 001 002 003 004 005; do
    if ! awk -v prefix="$MIGRATION_DIR/$number-" 'index($2, prefix) == 1 { count++ } END { exit count != 1 }' "$MANIFEST"; then
        echo "Missing or duplicate immutable migration checksum for $number" >&2
        exit 1
    fi
done

if command -v sha256sum >/dev/null 2>&1; then
    sha256sum -c "$MANIFEST"
else
    shasum -a 256 -c "$MANIFEST"
fi

if [ -n "${BASE_SHA:-}" ] && git cat-file -e "$BASE_SHA:$MANIFEST" 2>/dev/null; then
    git show "$BASE_SHA:$MANIFEST" | while IFS= read -r baseline; do
        if ! awk -v baseline="$baseline" '$0 == baseline { found = 1 } END { exit !found }' "$MANIFEST"; then
            echo "Previously approved migration checksum was removed or changed: $baseline" >&2
            exit 1
        fi
    done
fi

# Every migration already present at the comparison base is immutable. New
# forward-only changesets are allowed because they do not exist in BASE_SHA.
if [ -n "${BASE_SHA:-}" ] && git cat-file -e "$BASE_SHA:$MIGRATION_DIR" 2>/dev/null; then
    BASE_MIGRATIONS=$(git ls-tree -r --name-only "$BASE_SHA" -- "$MIGRATION_DIR")
    for path in $BASE_MIGRATIONS; do
        if ! git diff --quiet "$BASE_SHA" "${HEAD_SHA:-HEAD}" -- "$path"; then
            echo "Previously tracked Liquibase migration changed relative to base $BASE_SHA: $path" >&2
            exit 1
        fi
    done
fi
