#!/usr/bin/env bash
# From the repository root: mvn -pl hydro compile && bash hydro/download-ilet-water.sh
# Uses Sentinel-2 COG range requests, GDAL, Java 17+, gzip and sha256sum.
# Writes only to the cache, then compares the reconstructed payload to the repository.
set -euo pipefail
export LC_ALL=C
cd "$(dirname "$0")/.."
cache=${1:-hydro/target/ilet-scenes}
classes=${ILET_CLASSES:-hydro/target/classes}
mkdir -p "$cache"
temp=$(mktemp -d "$cache/.chips.XXXXXXXX")
trap 'rm -rf -- "$temp"' EXIT
base=https://sentinel-cogs.s3.us-west-2.amazonaws.com/sentinel-s2-l2a-cogs/39/V/UC/2026
export GDAL_HTTP_CONNECTTIMEOUT=30 GDAL_HTTP_TIMEOUT=90 GDAL_HTTP_MAX_RETRY=3 GDAL_HTTP_RETRY_DELAY=2

chip(){
    local key=$1 scene=$2 band=$3 hash=$4
    local src="$base/${key:0:1}/$scene/$band.tif" name="$band$key"
    if [[ ! -f "$cache/$name.raw" ]]; then
        # Extract the 5.6 x 3.8 km rectangle on the original 10 m grid. SCL has
        # a 20 m native pitch, one class is copied to four 10 m pixel centres.
        echo "$src"
        GDAL_DISABLE_READDIR_ON_OPEN=EMPTY_DIR gdal_translate -q -of GTiff \
            -projwin 333600 6227500 339200 6223700 -outsize 560 380 -r nearest -ovr NONE \
            "/vsicurl/$src" "$temp/$name.tif"
        gdal_translate -q -of ENVI -co INTERLEAVE=BIP "$temp/$name.tif" "$temp/$name.raw"
        printf '%s  %s\n' "$hash" "$temp/$name.raw" | sha256sum -c -
        mv "$temp/$name.raw" "$cache/$name.raw"
    else
        printf '%s  %s\n' "$hash" "$cache/$name.raw" | sha256sum -c -
    fi
}

# Pin the exact bytes consumed by Java, independent of TIFF compression.
chip 416 S2B_39VUC_20260416_0_L2A B03 40ff613a96839d70104a96e87ce180a0dd2ee2bfb3cb88c5c331d059000a4c13
chip 416 S2B_39VUC_20260416_0_L2A B08 dcf9fc61e42352223b0578c4eb58bb9de873d7152818b51c8abc59b61fca62c0
chip 416 S2B_39VUC_20260416_0_L2A SCL bccab935488ef09e372e8c1ac61d3ece601fa7dac078cf4525e118a6fe5a3983
chip 423 S2B_39VUC_20260423_0_L2A B03 7fc0ff29ecd95fa153c3795a9b9c62135767968f9ebce7b2c3bb6482b1fa026a
chip 423 S2B_39VUC_20260423_0_L2A B08 eed400b7717f6a6c235875ad4bf016c8ec9497c6a5e07e4e1c3d2fa8f632126a
chip 423 S2B_39VUC_20260423_0_L2A SCL d3dca25b88ed067e47b09c21fe422c587f425d3c299ba7fbee875802808bec07
chip 503 S2B_39VUC_20260503_0_L2A B03 16e6509f825b7ec6018f73e11de4a104aa378d18dea675ecf286ab88cc8c0789
chip 503 S2B_39VUC_20260503_0_L2A B08 c79296c65f741376087e26f600efda341e9dd1385139b3607f42ca06ac666546
chip 503 S2B_39VUC_20260503_0_L2A SCL dfd66680093b09bc7b95c09d332f108a1253119d0293ee574024a81ff4c44cc7
chip 705 S2B_39VUC_20260705_0_L2A B03 b835257b1db3b61a0081d91b7de633d4b9800db2f87add59230f9cf8bd07b7f6
chip 705 S2B_39VUC_20260705_0_L2A B08 9d740c33171e498e18846d43b84d98f4de0967ec6b7b3c7bf1f9e551d40b8e88
chip 705 S2B_39VUC_20260705_0_L2A SCL cfac8001981cfc7a222efde0cf612a73ba96429bff30a1d7f88030d8bd18a412
chip 829 S2C_39VUC_20260829_0_L2A B03 661bca3f019ba45a74c82388814c8d8cc06a87c47c8428ce5ff9fc3bdfbd1bac
chip 829 S2C_39VUC_20260829_0_L2A B08 c5d9c54ff4cb4feafeec7803f8984917288e45cef7e9142337cc73bb6cd69bff
chip 829 S2C_39VUC_20260829_0_L2A SCL 25ab5325b17693a660947d0d8415169478b2efd89890a1f72a14f8f1943a0233
chip 905 S2C_39VUC_20260905_0_L2A B03 286477ddda26f39c1787635fca680cdcad416fcc079c9da2f7328a433ec02bd6
chip 905 S2C_39VUC_20260905_0_L2A B08 09ffd748a2cf83e7ff08ea7b3ce252d65c9a8cd60e7666b7a56476e5de4d4f42
chip 905 S2C_39VUC_20260905_0_L2A SCL ba17b38c207eeef97f4045f5b0d935794c4e2fdc8da080bca8eeeb464d10d783

java -cp "$classes" ru.eljah.ushu.hydro.IletWater hydro/data docs/data/ilet-ways.csv \
    core/src/main/resources/assets/yushut.bin "$cache" "$cache/ilet-water.bin"
# Comparing the expanded contents also works with different zlib versions.
gzip -dc "$cache/ilet-water.bin" >"$temp/observations"
gzip -dc hydro/data/ilet-water.bin | cmp - "$temp/observations"
echo "Seasonal evidence matches hydro/data/ilet-water.bin"
