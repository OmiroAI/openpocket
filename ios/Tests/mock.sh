#!/bin/bash
set -euo pipefail
cd "$(dirname "$0")/.."
mkdir -p build
swiftc -D MOCK_HARDWARE App/{Recording,Library,Pocket}.swift Tests/{Hardware,Flows}.swift -o build/mock-checks
./build/mock-checks
