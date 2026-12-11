import sys
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))

from eval.evaluate import NOT_SURE, metrics


def test_not_sure_lowers_recall_but_not_precision():
    report = metrics([("a", "a"), ("a", "a"), ("a", NOT_SURE), ("a", "b"), ("b_healthy", "a")])
    assert (report["answered"], report["accuracy_of_answers"], report["accuracy_of_all_photos"]) == (4, 0.5, 0.4)
    assert report["per_class"]["a"] == {"photos": 4, "precision": 0.667, "recall": 0.5}
    assert report["per_class"]["b"] == {"photos": 0, "precision": 0.0, "recall": None}
    assert report["confusion"]["a"] == {"a": 2, "b": 1, NOT_SURE: 1}
    assert report["healthy_or_sick_right"] == 0.75


def test_no_photos_is_no_number():
    assert metrics([])["accuracy_of_answers"] is None
