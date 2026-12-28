#!/bin/sh
set -eu
cat app/src/main/assets/catalog.js tests/catalog.js | node
{ cat tests/player.js app/src/main/assets/player.js; echo 'checkPlayer();'; } | node
