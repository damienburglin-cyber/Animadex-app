#!/bin/sh
# Short summary of tools/jvm-test.sh for the TDD loop.
"$(dirname "$0")/jvm-test.sh" 2>&1 | grep -E "^(OK|Tests run|[0-9]+\) )|AssertionError|Exception|error:" | head -${1:-12}
