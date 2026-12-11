"""CLI: python -m bri prepare | finalize

prepare  — 날씨를 받아 규칙 엔진으로 평가하고 work/claude_input.json 을 쓴다.
finalize — Claude 출력을 검증해 docs/latest.json 과 history 를 쓴다.
좌표는 환경변수에서만 읽고 어떤 파일에도 쓰지 않는다.
"""
import argparse
import json
import os
import shutil
import sys
from datetime import datetime, timedelta
from pathlib import Path

from . import kma, openmeteo, publish
from .claude_io import build_claude_input, validate_claude_output
from .engine import build_model_windows, evaluate_slot, reference_score
from .rules import DEFAULT_RULES_PATH, REPO_ROOT, load_rules
from .series import window_hours

HOURLY_VARS = ("temp", "precip", "snowfall", "pty")


def _gh_output(key: str, value: str) -> None:
    path = os.environ.get("GITHUB_OUTPUT")
    if path:
        with open(path, "a", encoding="utf-8") as f:
            f.write(f"{key}={value}\n")


def _write_json(path: Path, data) -> None:
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(json.dumps(data, ensure_ascii=False, indent=1), encoding="utf-8", newline="\n")


def _hourly(series: list, windows: dict, start: datetime, end: datetime) -> dict:
    """모델별 시간표. 라벨은 창 안의 실제 시각에서 만든다(발표 시각에 따라 시작이 늦은 출처가 있다)."""
    hours = {s.model: window_hours(s, start, end) for s in series}
    return {model: {"hours": hours.get(model, []), **{v: w[v] for v in HOURLY_VARS}}
            for model, w in windows.items()}


def _coords() -> dict[str, tuple[float, float]] | None:
    """좌표 환경변수 4개. 하나라도 없거나 숫자가 아니면 None(값은 출력하지 않는다)."""
    try:
        return {"home": (float(os.environ["HOME_LAT"]), float(os.environ["HOME_LON"])),
                "work": (float(os.environ["WORK_LAT"]), float(os.environ["WORK_LON"]))}
    except (KeyError, ValueError):
        return None


def cmd_prepare(args) -> int:
    rules = load_rules()
    now = publish.kst_now()
    run = publish.resolve_run(now, args.run)
    date = now.date().isoformat()
    docs, work = Path(args.docs), Path(args.work)

    reason = publish.should_skip(docs, date, run, now, rules, args.force)
    if reason:
        print(f"건너뜀: {date} {run} — {reason}")
        _gh_output("skip", "true")
        return 0

    coords = _coords()
    if coords is None:
        if args.skip_if_no_secrets:
            print("건너뜀: 좌표 Secrets 없음(외부 저장소 PR 등)")
            _gh_output("skip", "true")
            return 0
        print("좌표 환경변수가 없거나 잘못됨", file=sys.stderr)
        return 2
    key = os.environ.get("KMA_SERVICE_KEY", "")
    series = {}
    for point, (lat, lon) in coords.items():
        try:
            s = openmeteo.fetch_point(lat, lon, rules["openmeteo_models"])
        except openmeteo.OpenMeteoError as e:
            print(f"Open-Meteo 조회 실패({point}): {e}", file=sys.stderr)
            return 1
        k = kma.fetch_point(lat, lon, key, now, rules["kma_model_name"])
        if k is None:
            print(f"기상청 단기예보 없음({point}) — 이 출처를 빼고 진행", file=sys.stderr)
        else:
            s.append(k)
        series[point] = s

    models_used = []
    for name in rules["openmeteo_models"] + [rules["kma_model_name"]]:
        if any(any(m.model == name for m in ss) for ss in series.values()):  # 계산에 쓰인 모델
            models_used.append(name)

    state_slots, input_slots = [], []
    for slot_id in publish.slots_for_run(run):
        conf = rules["slots"][slot_id]
        points, hourly = {}, {}
        for point, (a, b) in conf["points"].items():
            start, end = publish.window_bounds(date, a, b)
            windows = build_model_windows(series[point], start, end)
            points[point] = windows
            hourly[point] = _hourly(series[point], windows, start, end)
        ev = evaluate_slot(points, rules)
        n = ev["features"]["n_models"] or 0
        if n < rules["min_models"]:
            print(f"쓸 수 있는 모델이 {n}개({slot_id}) — 최소 {rules['min_models']}개 미만이라 게시하지 않음",
                  file=sys.stderr)
            return 1
        state_slots.append({"id": slot_id, "time": conf["time"], "eval": ev, "weather_by_model": hourly})
        input_slots.append({"id": slot_id, "time": conf["time"], "eval": ev, "hourly": hourly})

    work.mkdir(parents=True, exist_ok=True)
    (work / "claude_output.json").unlink(missing_ok=True)
    state = {"date": date, "run": run, "models_used": models_used, "slots": state_slots}
    _write_json(work / "state.json", state)
    if args.state_dir:  # Claude 단계가 쓸 수 있는 작업 폴더 밖에 원본을 둔다
        _write_json(Path(args.state_dir) / "state.json", state)
    _write_json(work / "claude_input.json", build_claude_input(date, run, input_slots, rules))
    print(f"준비 완료: {date} {run}, 모델 {len(models_used)}개, 슬롯 {len(state_slots)}개")
    _gh_output("skip", "false")
    return 0


def _read_json(path: Path):
    try:
        return json.loads(path.read_text(encoding="utf-8"))
    except (OSError, ValueError):
        return None


def cmd_finalize(args) -> int:
    rules = load_rules()
    docs, work = Path(args.docs), Path(args.work)
    state = _read_json(Path(args.state_dir) / "state.json") if args.state_dir else _read_json(work / "state.json")
    if state is None:
        print("work/state.json 없음 — prepare가 건너뛰었거나 실패함", file=sys.stderr)
        return 1

    ids = [s["id"] for s in state["slots"]]
    rule_scores = {s["id"]: reference_score(s["eval"]) for s in state["slots"]}
    claude = validate_claude_output(_read_json(work / "claude_output.json"), ids, rule_scores, rules)
    source = "claude" if claude else "rule"

    results = [publish.final_slot(s["id"], state["date"], s["time"], s["eval"],
                                  claude[s["id"]] if claude else None, s["weather_by_model"], rules)
               for s in state["slots"]]
    previous = _read_json(docs / "latest.json")
    generated_at = publish.kst_now().isoformat(timespec="seconds")
    latest = publish.assemble_latest(state["date"], state["run"], generated_at, results, previous,
                                     source, state["models_used"])

    _write_json(docs / "latest.json", latest)
    _write_json(publish.history_path(docs, state["date"], state["run"]), latest)
    shutil.copyfile(DEFAULT_RULES_PATH, docs / "rules.json")

    lines = [f"### 주행 지수 {state['date']} {state['run']} (source: {source})"]
    lines += [f"- {s['id']} {s['time']}: {s['score']}점 {s['grade']} — {s['summary']}" for s in latest["slots"]]
    print("\n".join(lines))
    summary = os.environ.get("GITHUB_STEP_SUMMARY")
    if summary:
        with open(summary, "a", encoding="utf-8") as f:
            f.write("\n".join(lines) + "\n")
    return 0


def main(argv: list[str] | None = None) -> int:
    for stream in (sys.stdout, sys.stderr):  # Windows 콘솔(cp949)에서도 한국어·기호 출력
        if hasattr(stream, "reconfigure"):
            stream.reconfigure(encoding="utf-8", errors="replace")
    p = argparse.ArgumentParser(prog="bri")
    sub = p.add_subparsers(dest="cmd", required=True)
    pp = sub.add_parser("prepare")
    pp.add_argument("--work", default=str(REPO_ROOT / "work"))
    pp.add_argument("--docs", default=str(REPO_ROOT / "docs"))
    pp.add_argument("--run", choices=("am", "pm", "auto"), default=None)
    pp.add_argument("--force", action="store_true")
    pp.add_argument("--state-dir", default=None, help="state.json 원본을 작업 폴더 밖에도 쓴다")
    pp.add_argument("--skip-if-no-secrets", action="store_true", help="좌표가 없으면 실패 대신 건너뛴다")
    pf = sub.add_parser("finalize")
    pf.add_argument("--work", default=str(REPO_ROOT / "work"))
    pf.add_argument("--docs", default=str(REPO_ROOT / "docs"))
    pf.add_argument("--state-dir", default=None, help="state.json 을 이 폴더에서 읽는다(prepare 와 같은 값)")
    args = p.parse_args(argv)
    return cmd_prepare(args) if args.cmd == "prepare" else cmd_finalize(args)


if __name__ == "__main__":
    sys.exit(main())
