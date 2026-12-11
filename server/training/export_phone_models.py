"""Makes the photo models small enough to travel inside the app: app/src/main/assets/models/<name>.onnx

    python -m training.export_phone_models          (from server/)

Only the stored weights are halved (float32 -> float16 plus one Cast each); the phone still calculates in float32, so
the answers stay the server's. Checked at the end: largest difference against the server's model on random input.

The soybean and wheat models share one frozen backbone (see train_crop_disease.py), so they become one file with two
outputs: the backbone from the .keras file, the two heads out of the TFLite files.
"""

import os
import tempfile
from pathlib import Path

os.environ["KERAS_BACKEND"] = "torch"  # this backend can write ONNX without another package

import numpy as np
import onnx
import onnxruntime as ort
from onnx import TensorProto, helper, numpy_helper

SERVER = Path(__file__).resolve().parents[1]
DISEASE = SERVER / "app/services/disease_ai"
OUT = SERVER.parent / "app/src/main/assets/models"
SOURCES = {
    "photo_gate": SERVER / "models/photo_gate.onnx",
    "disease_v2": DISEASE / "disease_model_v2.onnx",
    "pest_v2": SERVER / "models/best.onnx",
}
CROPS = ("soybean", "wheat")
PHONE_IR_VERSION = 10  # newest file format that the ONNX Runtime in the app (1.19) can read


def halve_weights(model: onnx.ModelProto) -> onnx.ModelProto:
    casts, weights = [], []
    for w in model.graph.initializer:
        if w.data_type != TensorProto.FLOAT or np.prod(w.dims) < 256:
            weights.append(w)
            continue
        half = numpy_helper.to_array(w).astype(np.float16)
        weights.append(numpy_helper.from_array(half, w.name + "_f16"))
        casts.append(helper.make_node("Cast", [w.name + "_f16"], [w.name], to=TensorProto.FLOAT))
    nodes = [*casts, *model.graph.node]
    del model.graph.initializer[:], model.graph.node[:]
    model.graph.initializer.extend(weights)
    model.graph.node.extend(nodes)
    model.ir_version = min(model.ir_version, PHONE_IR_VERSION)
    return model


def head_weights(interpreter) -> list[np.ndarray]:
    """Kernel and bias of the two dense layers, in the order they run."""
    found = []
    for op in interpreter._get_ops_details():
        if op["op_name"] == "FULLY_CONNECTED":
            kernel, bias = (interpreter.get_tensor(i) for i in op["inputs"][1:3])
            found += [kernel.T, bias]
    return found


def export_crops() -> None:
    import keras
    from ai_edge_litert.interpreter import Interpreter, OpResolverType

    base = keras.models.load_model(DISEASE / "disease_model_finetuned_best.keras", compile=False)
    # Without the default delegate the interpreter keeps every weight readable.
    lite = {c: Interpreter(str(DISEASE / f"{c}_disease_model.tflite"), experimental_preserve_all_tensors=True,
                           experimental_op_resolver_type=OpResolverType.BUILTIN_WITHOUT_DEFAULT_DELEGATES) for c in CROPS}
    features, outputs = base.layers[1].output, []
    for crop, interpreter in lite.items():
        interpreter.allocate_tensors()
        weights = head_weights(interpreter)
        dense = [keras.layers.Dense(weights[0].shape[1], "relu"), keras.layers.Dense(weights[2].shape[1], "softmax", name=crop)]
        outputs.append(dense[1](dense[0](features)))
        dense[0].set_weights(weights[:2])
        dense[1].set_weights(weights[2:])
    model = keras.Model(base.inputs, outputs)
    model(np.zeros((1, 224, 224, 3), dtype=np.float32))  # Keras exports only a model that has run once

    out = OUT / "crop_disease_v1.onnx"
    with tempfile.TemporaryDirectory() as folder:
        full = Path(folder) / "full.onnx"
        model.export(str(full), format="onnx", verbose=False)
        onnx.save(halve_weights(onnx.load(full)), out)
    onnx.checker.check_model(str(out))

    session = ort.InferenceSession(str(out), providers=["CPUExecutionProvider"])
    wanted = session.get_inputs()[0]
    worst = 0.0
    for seed in range(5):
        x = np.random.default_rng(seed).random((1, 224, 224, 3), dtype=np.float32)
        for answer, interpreter in zip(session.run(None, {wanted.name: x}), lite.values()):
            interpreter.set_tensor(interpreter.get_input_details()[0]["index"], x)
            interpreter.invoke()
            worst = max(worst, float(np.abs(answer - interpreter.get_tensor(interpreter.get_output_details()[0]["index"])).max()))
    print(f"crop_disease_v1: {out.stat().st_size / 1e6:.1f} MB, input {wanted.name} {wanted.shape}, "
          f"outputs {[(o.name, o.shape) for o in session.get_outputs()]} = {CROPS}, largest difference {worst:.5f}")


def main() -> None:
    export_crops()
    rng = np.random.default_rng(0)
    for name, source in SOURCES.items():
        out = OUT / f"{name}.onnx"
        onnx.save(halve_weights(onnx.load(source)), out)
        onnx.checker.check_model(str(out))
        before, after = (ort.InferenceSession(str(p), providers=["CPUExecutionProvider"]) for p in (source, out))
        wanted = before.get_inputs()[0]
        x = rng.random(wanted.shape, dtype=np.float32)
        a, b = (s.run(None, {wanted.name: x})[0] for s in (before, after))
        print(f"{name}: {source.stat().st_size / 1e6:.1f} -> {out.stat().st_size / 1e6:.1f} MB, input {wanted.name} {wanted.shape}, "
              f"output {a.shape}, largest difference {np.abs(a - b).max():.5f}")


if __name__ == "__main__":
    main()
