"""Produces the SCNet stem model Karaoke downloads, from the export it is built on.

Karaoke's stem separator (shared/src/jvmSharedMain/.../karaoke/StemSeparator.kt) is
written against one graph and nothing else: a complex `[1, 4, 2049, 338]` input
(7.85 s at 44.1 kHz, hop 1024, n_fft 4096, L re/L im/R re/R im), a
`[1, 4, 4, 2049, 338]` output, stems first and then L/R in re/im. Its BINS and
FRAMES come from that shape, so a different export is a change to the Kotlin,
not an asset swap.

The export is demixr/scnet-executorch v0.1.2 (`scnet_cpu.onnx`, 52,271,228 bytes,
MIT). Float16 halves it to 27 MB with nothing measurable lost: on the same input
the two agree to a cosine of 0.999994, the largest difference is 0.007, and a
segment takes about the same time.

int8 was tried first and is not worth it for this graph. Dynamic quantisation
only reaches MatMul, Gemm and LSTM, which leaves the convolution weights (most
of the file) in float32 and lands at 47 MB; quantising the convolutions properly
needs a calibration set of music and a listening check, neither of which this
repo can do reproducibly. Hence float16, and the asset is named for what it is.

    python3 native/onnxruntime/scnet_model.py out/            # download and convert
    python3 native/onnxruntime/scnet_model.py out/ --source scnet_cpu.onnx

Writes out/model_stems_scnet_fp16.onnx and prints the size and SHA-256 that
AutomixModels.STEMS has to carry. Attach the file to the release under that
name, beside the APK.
"""
import argparse
import hashlib
import os
import sys
import urllib.request

import numpy as np
import onnx
from onnxconverter_common import float16

SOURCE_URL = (
    "https://github.com/demixr/scnet-executorch/releases/download/v0.1.2/scnet_cpu.onnx"
)
ASSET_NAME = "model_stems_scnet_fp16.onnx"
# What StemSeparator reads, checked below so a different export cannot slip through.
INPUT_SHAPE = [1, 4, 2049, 338]
OUTPUT_SHAPE = [1, 4, 4, 2049, 338]


def shape_of(value_info):
    return [d.dim_value for d in value_info.type.tensor_type.shape.dim]


def download(target):
    if not os.path.exists(target):
        print(f"fetching {SOURCE_URL}")
        urllib.request.urlretrieve(SOURCE_URL, target)
    return target


def convert(source, target):
    model = onnx.load(source, load_external_data=False)
    half = float16.convert_float_to_float16(model, keep_io_types=True)
    onnx.save(half, target)


def verify(source, target):
    import onnxruntime as ort

    for path in (source, target):
        model = onnx.load(path, load_external_data=False)
        got_in = shape_of(model.graph.input[0])
        got_out = shape_of(model.graph.output[0])
        if got_in != INPUT_SHAPE:
            sys.exit(f"{path}: input {got_in}, StemSeparator needs {INPUT_SHAPE}")
        if got_out != OUTPUT_SHAPE:
            sys.exit(f"{path}: output {got_out}, StemSeparator needs {OUTPUT_SHAPE}")

    options = ort.SessionOptions()
    options.intra_op_num_threads = 1
    options.enable_cpu_mem_arena = False
    rng = np.random.RandomState(7)
    x = np.zeros(INPUT_SHAPE, dtype=np.float32)
    for channel in range(INPUT_SHAPE[1]):
        x[:, channel] = rng.randn(*INPUT_SHAPE[2:]).astype(np.float32) * 0.2

    def run(path):
        session = ort.InferenceSession(path, options, providers=["CPUExecutionProvider"])
        return session.run(None, {session.get_inputs()[0].name: x})[0]

    exact = run(source)
    rounded = run(target)
    if not np.isfinite(rounded).all():
        sys.exit(f"{target}: the converted model produced values that are not finite")
    a, b = exact.ravel(), rounded.ravel()
    cosine = float(a @ b / (np.linalg.norm(a) * np.linalg.norm(b)))
    print(f"cosine against the float export: {cosine:.6f}")
    print(f"largest difference: {float(np.abs(exact - rounded).max()):.6f}")
    if cosine < 0.999:
        sys.exit("the converted model does not follow the float export closely enough")


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("out_dir")
    parser.add_argument("--source", help="an scnet_cpu.onnx already on disk")
    args = parser.parse_args()

    os.makedirs(args.out_dir, exist_ok=True)
    source = args.source or download(os.path.join(args.out_dir, "scnet_cpu.onnx"))
    target = os.path.join(args.out_dir, ASSET_NAME)
    convert(source, target)
    verify(source, target)

    data = open(target, "rb").read()
    print(f"{ASSET_NAME}: {len(data)} bytes")
    print(f"sha256 {hashlib.sha256(data).hexdigest()}")
    print("Attach it to the release under this name and put both figures in")
    print("app/src/main/java/khaled/hassan/tune13/playback/smart/AutomixModels.kt")


if __name__ == "__main__":
    main()
