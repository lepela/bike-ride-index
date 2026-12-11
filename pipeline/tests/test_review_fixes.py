"""agy 리뷰(PR #1) 지적에 대한 회귀 테스트."""
import io
import json
import unittest
from datetime import datetime
from unittest.mock import patch

from bri import openmeteo
from bri.claude_io import build_claude_input, validate_claude_output
from bri.engine import reference_score
from bri.publish import rule_summary
from bri.rules import load_rules
from bri.series import ModelSeries, window_hours

GOOD_SLOT = {"id": "commute_in", "score": 59, "confidence": "보통", "summary": "서리 결빙 주의",
             "reasons": ["기온 2°C, 이슬점 차 0.5°C"], "deviation_reason": None}


class _Resp(io.BytesIO):
    def __enter__(self):
        return self

    def __exit__(self, *exc):
        return False


class TestOpenMeteoErrorHidesCoordinates(unittest.TestCase):
    """I-1: 오류 메시지에 API 응답 원문(좌표 포함 가능)을 넣지 않는다."""

    def test_reason_not_in_error(self):
        body = json.dumps({"error": True, "reason": "Parameter latitude=37.5665 out of range"}).encode()
        with patch("urllib.request.urlopen", side_effect=lambda *a, **k: _Resp(body)), \
                patch("time.sleep"):
            with self.assertRaises(openmeteo.OpenMeteoError) as cm:
                openmeteo.fetch_point(37.566512, 126.978012, ["ecmwf_ifs025"])
        self.assertNotIn("37.5665", str(cm.exception))
        self.assertNotIn("126.97", str(cm.exception))


class TestReferenceScore(unittest.TestCase):
    """I-2: Claude 편차 검증은 하한을 적용한 기준 점수와 비교한다."""

    def test_floor_applied_reference(self):
        ev = {"rule_score": 80, "floor_cap": 59, "floor_label": "ice"}
        self.assertEqual(reference_score(ev), 59)
        self.assertEqual(reference_score({"rule_score": 30, "floor_cap": 39, "floor_label": "snow"}), 30)
        self.assertEqual(reference_score({"rule_score": 72, "floor_cap": None, "floor_label": None}), 72)

    def test_claude_matching_floor_is_accepted(self):
        out = {"slots": [GOOD_SLOT]}
        ref = {"commute_in": reference_score({"rule_score": 80, "floor_cap": 59, "floor_label": "ice"})}
        self.assertIsNotNone(validate_claude_output(out, ["commute_in"], ref, load_rules()))

    def test_input_carries_reference_score(self):
        ev = {"rule_score": 80, "floor_cap": 59, "floor_label": "ice", "ice_risk": "낮음", "confidence": "높음",
              "features": {}}
        d = build_claude_input("2026-11-24", "am", [{"id": "commute_in", "time": "08:30", "eval": ev, "hourly": {}}],
                               load_rules())
        self.assertEqual(d["slots"][0]["reference_score"], 59)


class TestWindowHours(unittest.TestCase):
    """I-3: 시간표 라벨은 창 안의 실제 시각에서 만든다."""

    def test_series_starting_late(self):
        s = ModelSeries("kma_vilage", [datetime(2026, 11, 24, 9), datetime(2026, 11, 24, 10)],
                        {"temp": [1.0, 2.0]})
        self.assertEqual(window_hours(s, datetime(2026, 11, 24, 8), datetime(2026, 11, 24, 10)), ["09:00", "10:00"])


class TestValidationMinor(unittest.TestCase):
    """M-1: 빈 문자열·공백 reasons 는 거부한다."""

    def test_blank_reasons_rejected(self):
        out = {"slots": [dict(GOOD_SLOT, reasons=["", "   "])]}
        self.assertIsNone(validate_claude_output(out, ["commute_in"], {"commute_in": 59}, load_rules()))


class TestSummaryMinor(unittest.TestCase):
    """M-3: 0.05mm/h 미만은 「강수 없음」."""

    def test_tiny_precip_is_none(self):
        ev = {"ice_risk": "없음", "features": {"precip_median": 0.02, "snow_models": 0, "apparent_c": 3.0}}
        self.assertTrue(rule_summary(ev).startswith("강수 없음"))


class TestRereviewPipeline(unittest.TestCase):
    """agy 재리뷰 N-4·N-5."""

    def test_final_slot_reports_floor_when_rule_exceeds_cap(self):
        # N-5: Claude 가 하한에 맞춰 59점을 내도 하한 적용 사실과 하한 적용 기준 점수를 게시한다
        from bri.publish import final_slot
        ev = {"rule_score": 80, "floor_cap": 59, "floor_label": "ice", "ice_risk": "낮음", "confidence": "높음",
              "features": {"precip_median": 0.0, "snow_models": 0, "apparent_c": 1.0}}
        claude = dict(GOOD_SLOT)
        claude.pop("id")
        s = final_slot("commute_in", "2026-11-24", "08:30", ev, claude, {}, load_rules())
        self.assertEqual((s["score"], s["rule_score"], s["floor_applied"]), (59, 59, "ice"))

    def test_final_slot_no_floor_label_when_rule_under_cap(self):
        from bri.publish import final_slot
        ev = {"rule_score": 30, "floor_cap": 39, "floor_label": "snow", "ice_risk": "없음", "confidence": "낮음",
              "features": {"precip_median": 0.0, "snow_models": 2, "apparent_c": -3.0}}
        s = final_slot("commute_in", "2026-11-24", "08:30", ev, None, {}, load_rules())
        self.assertEqual((s["score"], s["rule_score"], s["floor_applied"]), (30, 30, None))


if __name__ == "__main__":
    unittest.main()
