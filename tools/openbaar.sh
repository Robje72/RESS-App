#!/usr/bin/env bash
# Zet de testversie (concept) van de build uit README.md openbaar, alleen als die van precies deze commit is.
set -euo pipefail
n=$(sed -nE 's/.*<!--build-->([0-9]+)<!--\/build-->.*/\1/p' README.md | head -1)
test -n "$n" || { echo "Geen buildnummer in README.md"; exit 1; }
lijst=$(gh api "repos/$GITHUB_REPOSITORY/releases?per_page=100" --jq ".[] | select(.tag_name == \"build-$n\") | \"\(.id) \(.draft) \(.target_commitish)\"")
if grep -q " false " <<< "$lijst"; then echo "Build $n is al openbaar. Er verandert niets."; exit 0; fi
if [ -z "$lijst" ]; then echo "Build $n heeft geen testversie. Er is niets openbaar gezet."; exit 1; fi
if [ "$(wc -l <<< "$lijst")" -ne 1 ]; then echo "Er is meer dan een testversie van build $n. Er is niets openbaar gezet."; exit 1; fi
read -r id _ commit <<< "$lijst"
if [ "$commit" != "$GITHUB_SHA" ]; then echo "De testversie van build $n is van een andere commit ($commit). Bouw en test eerst deze."; exit 1; fi
gh api -X PATCH "repos/$GITHUB_REPOSITORY/releases/$id" -F draft=false -f make_latest=true --jq '"Openbaar: " + .html_url'
