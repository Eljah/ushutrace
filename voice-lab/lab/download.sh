#!/usr/bin/env bash
set -eu
mkdir -p data cache out teacher
function download_asset() {
  if [ ! -f "$2" ]; then
    curl -fsSL --retry 3 "$1" -o "$2.part"
    mv "$2.part" "$2"
  fi
}
hf=https://huggingface.co
download_asset "$hf/datasets/issai/tatar-speech-commands/resolve/2f6b612005d75c3eb82e35b927ae5b8837914cd4/tatar_speech_commands_dataset.zip" cmds.zip
echo "4a595859d1601783ea61d5690ebd772ef2bc67462a71b1ea2b583e167463be1a  cmds.zip" | sha256sum -c -
unzip -oq cmds.zip -d data
if [ "${1:-commands}" = commands ]; then exit 0; fi
for p in crowdsourced_web/{dev,test,train} audiobooks/{dev,test,train} crowdsourced_tg/train; do
  mkdir -p "data/${p%/*}"
  download_asset "$hf/datasets/yasalma/TatSC_ASR/resolve/3da29ce200d04a27c1696464f2653c982afb277f/$p.parquet" "data/$p.parquet"
done
sha256sum -c lab/parquet.sha256
if [ "$1" = audit ]; then
  download_asset "$hf/datasets/issai/TatSC/resolve/6a6ebff9babecb8ea95824a203a8117db0ba3297/TatSC.tar.gz" data/original.tgz
  echo "0c497fa326040171f20578d10c5d7f3f6c44bda31e101050ff3c21050b71c4c1  data/original.tgz" | sha256sum -c -
fi
if [ "$1" = align ]; then
  for p in config.json vocab.json pytorch_model.bin; do
    download_asset "$hf/anton-l/wav2vec2-large-xlsr-53-tatar/resolve/2e94f8523c498d5d5f1fc05cda4b090a4c1482aa/$p" "teacher/$p"
  done
  echo "1d1ce4e373ef97deee7844ba668e49e2cf99924c686db080b235a0c0b0d4cbee  teacher/pytorch_model.bin" | sha256sum -c -
fi
mkdir -p external
download_asset "https://codeload.github.com/zaryana223/Text-and-Audio-Corpora-for-Natural-Language-Understanding-in-Russian-and-Tatar/zip/355757942a403fd2b7117b681f3090a58ae4123d" external/xsid.zip
