#!/bin/sh
set -eu
cat app/src/main/assets/catalog.js tests/catalog.js | node
{
    cat tests/player.js
    # Installed again by the checks that start from a fresh page.
    echo 'function install() {'
    cat app/src/main/assets/player.js
    echo '}'
    echo 'install(); checkPlayer();'
} | node
{ cat tests/trace.js; echo 'checkTrace(() => '; cat app/src/main/assets/trace.js; echo ');'; } | node
