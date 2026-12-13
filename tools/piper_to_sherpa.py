"""Prepare a raw Piper voice for sherpa-onnx: adds the metadata sherpa reads and writes tokens.txt.
usage: piper_to_sherpa.py <voice-dir>   (dir has model.onnx and model.onnx.json)"""
import json, os, sys
import onnx

d = sys.argv[1]
cfg = json.load(open(os.path.join(d, "model.onnx.json"), encoding="utf-8"))
m = onnx.load(os.path.join(d, "model.onnx"))
meta = {
    "model_type": "vits",
    "comment": "piper",
    "language": cfg.get("language", {}).get("name_english", "Persian"),
    "voice": cfg["espeak"]["voice"],
    "has_espeak": 1,
    "n_speakers": cfg.get("num_speakers", 1),
    "sample_rate": cfg["audio"]["sample_rate"],
}
for k, v in meta.items():
    e = m.metadata_props.add(); e.key = k; e.value = str(v)
onnx.save(m, os.path.join(d, "model.onnx"))
with open(os.path.join(d, "tokens.txt"), "w", encoding="utf-8") as f:
    for tok, ids in cfg["phoneme_id_map"].items():
        f.write(f"{tok} {ids[0]}\n")
os.remove(os.path.join(d, "model.onnx.json"))
print("prepared", d, meta)
