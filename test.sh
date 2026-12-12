#!/usr/bin/env sh
set -eu
rm -rf out
mkdir -p out
javac -d out $(find src/main/java src/test/java -name '*.java')
java -cp out example.checkout.CheckoutExperimentTest

