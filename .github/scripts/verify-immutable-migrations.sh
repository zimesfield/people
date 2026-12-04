#!/bin/sh
set -eu

MIGRATION='backend/src/main/resources/db/changelog/changes/001-tenant-identity-foundation.yaml'
EXPECTED_SHA256='9cb14f339b23f669c3847290d66f821a6b7983dc366d62bedcff780d2ab3d16f'
MANIFEST='.migration-baselines/sha256'

if [ ! -f "$MIGRATION" ]; then
    echo "Missing immutable migration: $MIGRATION" >&2
    exit 1
fi

if command -v sha256sum >/dev/null 2>&1; then
    ACTUAL_SHA256=$(sha256sum "$MIGRATION" | awk '{print $1}')
else
    ACTUAL_SHA256=$(shasum -a 256 "$MIGRATION" | awk '{print $1}')
fi

if [ "$ACTUAL_SHA256" != "$EXPECTED_SHA256" ]; then
    echo "Immutable migration checksum mismatch for $MIGRATION" >&2
    exit 1
fi

if [ ! -f "$MANIFEST" ] || ! grep -F "$EXPECTED_SHA256  $MIGRATION" "$MANIFEST" >/dev/null; then
    echo "Immutable migration checksum manifest is missing or inconsistent: $MANIFEST" >&2
    exit 1
fi

if [ -n "${BASE_SHA:-}" ] && git cat-file -e "$BASE_SHA:$MIGRATION" 2>/dev/null; then
    if ! git diff --quiet "$BASE_SHA" "${HEAD_SHA:-HEAD}" -- "$MIGRATION"; then
        echo "Previously tracked immutable migration changed relative to base $BASE_SHA" >&2
        exit 1
    fi
fi

# Every migration already present at the comparison base is immutable. New
# forward-only changesets are allowed because they do not exist in BASE_SHA.
MIGRATION_DIR='backend/src/main/resources/db/changelog/changes'
if [ -n "${BASE_SHA:-}" ] && git cat-file -e "$BASE_SHA:$MIGRATION_DIR" 2>/dev/null; then
    BASE_MIGRATIONS=$(git ls-tree -r --name-only "$BASE_SHA" -- "$MIGRATION_DIR")
    for path in $BASE_MIGRATIONS; do
        if ! git diff --quiet "$BASE_SHA" "${HEAD_SHA:-HEAD}" -- "$path"; then
            echo "Previously tracked Liquibase migration changed relative to base $BASE_SHA: $path" >&2
            exit 1
        fi
    done
fi

echo "Immutable migration verified: $MIGRATION ($ACTUAL_SHA256)"
