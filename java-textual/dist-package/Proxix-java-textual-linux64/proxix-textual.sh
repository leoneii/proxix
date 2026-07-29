#!/bin/sh
HERE="$(cd "$(dirname "$0")" && pwd)"
exec "$HERE/jre/bin/java" -jar "$HERE/proxix.jar" "$@"
