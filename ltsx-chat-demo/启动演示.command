#!/bin/zsh
set -eu
cd "$(dirname "$0")"
exec ./gradlew --offline runClient
