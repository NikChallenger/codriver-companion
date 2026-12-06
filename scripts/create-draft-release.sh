#!/usr/bin/env bash
set -euo pipefail

repository=$1
version=$2
if [[ ! "$version" =~ ^[0-9]+\.[0-9]+\.[0-9]+(-[0-9A-Za-z]+([.-][0-9A-Za-z]+)*)?$ ]]; then
  echo 'Invalid release version.' >&2
  exit 1
fi

tag="v$version"
asset="codriver-companion-$version.apk"
notes="docs/releases/$version.md"
api="repos/$repository"
commit=$(git rev-parse HEAD)
tag_ref="refs/tags/$tag"
test -s "dist/$asset"
test -s "$notes"

find_release() {
  gh api --paginate --slurp "$api/releases?per_page=100" |
    jq -ce --arg tag "$tag" '[.[][] | select(.tag_name == $tag)] | if length <= 1 then .[0] // {} else error("Duplicate release tag") end'
}

release=$(find_release)
if [[ "$release" != '{}' ]] && ! jq -e '.draft == true' <<< "$release" >/dev/null; then
  echo "Release $tag is already published." >&2
  exit 1
fi

existing_ref=$(git ls-remote --refs origin "$tag_ref")
if [[ -z "$existing_ref" && "$release" == '{}' ]]; then
  gh api --method POST "$api/git/refs" -f ref="$tag_ref" -f sha="$commit" >/dev/null
elif [[ "$existing_ref" != "$commit"$'\t'"$tag_ref" ]]; then
  echo "Tag $tag must point directly to the merged commit." >&2
  exit 1
fi

if [[ "$release" == '{}' ]]; then
  gh release create "$tag" "dist/$asset" --repo "$repository" --verify-tag --draft --title "$tag" --notes-file "$notes"
  exit 0
fi

existing_asset=$(jq -ce --arg name "$asset" '[.assets[] | select(.name == $name)] | .[0] // {}' <<< "$release")
if jq -e '.state == "uploaded" and .size > 0' <<< "$existing_asset" >/dev/null; then
  echo "Draft $tag already contains $asset."
  exit 0
fi
if [[ "$existing_asset" != '{}' ]]; then
  asset_id=$(jq -er '.id' <<< "$existing_asset")
  gh api --method DELETE "$api/releases/assets/$asset_id"
fi
gh release upload "$tag" "dist/$asset" --repo "$repository"
