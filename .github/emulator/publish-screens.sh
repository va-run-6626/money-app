#!/usr/bin/env bash
# Puts this run's screenshots on the "screens" branch as one fresh commit, replacing the
# last run's, so they can be looked at and compared with the design without a download.
# The branch holds only images and has no history; the code branches are never touched.
set -euo pipefail

src="screens-out/screens"
shopt -s nullglob
shots=("$src"/screen-*.png)
if [ ${#shots[@]} -eq 0 ]; then
  echo "No screenshots to publish."
  exit 0
fi

work="$(mktemp -d)"
cp "${shots[@]}" "$work/"
cd "$work"

{
  echo "# Screens"
  echo
  echo "Screenshots from the emulator run on \`${GITHUB_REF_NAME}\` at commit \`${GITHUB_SHA::7}\`."
  echo "Each push replaces them. Made-up data only."
  echo
  for f in screen-*.png; do echo "- [$f]($f)"; done
} > README.md

git init -q
git checkout -q -b screens
git config user.name "github-actions[bot]"
git config user.email "41898282+github-actions[bot]@users.noreply.github.com"
git add .
git commit -q -m "Screens from ${GITHUB_REF_NAME} at ${GITHUB_SHA::7}"
git push -q -f "https://x-access-token:${GITHUB_TOKEN}@github.com/${GITHUB_REPOSITORY}.git" screens
echo "Published ${#shots[@]} screenshots to the screens branch."
