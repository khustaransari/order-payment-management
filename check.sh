#!/bin/sh
set -eu
cd "$(dirname "$0")"
classes=$(mktemp -d)
trap 'rm -rf "$classes"' EXIT
java -m jdk.compiler/com.sun.tools.javac.Main -Xlint:all -Werror -d "$classes" \
  src/main/java/inventory/StockItem.java src/test/java/inventory/StockItemTest.java
java -cp "$classes" inventory.StockItemTest
