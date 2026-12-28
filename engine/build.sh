#!/bin/sh
# DK01 (Snapdragon QSD8250) 用の静的な実行ファイルを作る
set -e
cd "$(dirname "$0")"
# 作った人のフォルダ名が実行ファイルに残らないようにする
CLEAN="--remap-path-prefix=$(rustc --print sysroot)/lib/rustlib/src/rust=/rust --remap-path-prefix=$PWD=."
RUSTFLAGS="-C linker=rust-lld -C linker-flavor=ld.lld -C target-cpu=cortex-a8 $CLEAN" cargo build --release --target armv7-unknown-linux-musleabi
ls -l target/armv7-unknown-linux-musleabi/release/dkime
