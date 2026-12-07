#!/bin/sh
# signs modules/essentials.json so mochy trusts it; an edit without a fresh signature never shows in the app
set -e

key="${ESSENTIALS_KEY:-$HOME/.mochy-keys/essentials.pem}"
root="$(cd "$(dirname "$0")/../.." && pwd)"
list="$root/modules/essentials.json"
sig="$list.sig"

if [ ! -f "$key" ]; then
  echo "no signing key at $key (set ESSENTIALS_KEY to point at it)" >&2
  exit 1
fi

# the app checks the list's bytes exactly, so catch broken json before it goes out
python3 -m json.tool "$list" > /dev/null

tmp="$(mktemp)"
trap 'rm -f "$tmp" "$tmp.pub"' EXIT
openssl dgst -sha256 -sign "$key" -out "$tmp" "$list"
base64 < "$tmp" | tr -d '\n' > "$sig"

# check it the same way the app will, with only the public half
openssl ec -in "$key" -pubout -out "$tmp.pub" 2> /dev/null
openssl dgst -sha256 -verify "$tmp.pub" -signature "$tmp" "$list"

echo "signed $(python3 -c "import json,sys; d=json.load(open(sys.argv[1])); print('sequence', d.get('sequence'), 'with', len(d.get('packs', [])), 'packs')" "$list")"
echo "commit modules/essentials.json and modules/essentials.json.sig together"
