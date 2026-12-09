#!/usr/bin/env bash
set -euo pipefail

api_root="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
cd "$api_root"

fail() { printf '%s\n' "$*" >&2; exit 1; }

load_local_env() {
  [[ -f .env ]] || fail '먼저 ./scripts/harness.sh init으로 로컬 설정을 준비하세요.'
  while IFS='=' read -r key value || [[ -n "${key:-}" ]]; do
    value="${value%$'\r'}"
    case "$key" in
      ''|\#*) continue ;;
      DB_HOST|DB_PORT|DB_NAME|DB_USERNAME|DB_PASSWORD|MYSQL_ROOT_PASSWORD|API_PORT)
        case "$value" in
          \"*|\'*) fail '.env 값은 따옴표 없이 작성하세요. 셸 코드는 실행하지 않습니다.' ;;
        esac
        if [[ -z "${!key+x}" ]]; then export "$key=$value"; fi
        ;;
      *) fail ".env에 지원하지 않는 키가 있습니다: $key" ;;
    esac
  done < .env
}

doctor() {
  command -v java >/dev/null || fail 'Java 21이 필요합니다.'
  local java_major
  java_major="$(java -version 2>&1 | awk -F'"' 'NR==1 {split($2,v,"."); print v[1]}')"
  [[ "$java_major" == 21 ]] || fail "Java 21이 필요합니다. 현재 버전: $java_major"
  [[ -x ./mvnw ]] || fail '실행 가능한 Maven Wrapper가 없습니다.'
  printf '%s\n' 'Java 21: OK' 'Maven Wrapper: OK'
  if command -v curl >/dev/null && command -v python3 >/dev/null; then
    printf '%s\n' 'HTTP smoke 도구: OK'
  else
    printf '%s\n' 'HTTP smoke에는 curl과 Python 3가 필요합니다.'
  fi
  if command -v docker >/dev/null && docker info >/dev/null 2>&1; then
    printf '%s\n' 'Docker: OK (MySQL 통합 검증 가능)'
  else
    printf '%s\n' 'Docker: 사용 불가 (기본 검증은 가능, verify-db는 불가)'
  fi
}

init_env() {
  [[ ! -e .env ]] || fail '.env가 이미 있습니다. 덮어쓰지 않았습니다.'
  command -v openssl >/dev/null || fail '로컬 비밀번호 생성에 openssl이 필요합니다.'
  umask 077
  local db_secret root_secret
  db_secret="$(openssl rand -hex 24)"
  root_secret="$(openssl rand -hex 24)"
  {
    printf '%s\n' '# Local development only; plain KEY=value, no quotes.'
    printf '%s\n' 'DB_HOST=127.0.0.1' 'DB_PORT=13306' 'DB_NAME=astral_api' 'DB_USERNAME=astral_dev'
    printf 'DB_PASSWORD=%s\nMYSQL_ROOT_PASSWORD=%s\n' "$db_secret" "$root_secret"
    printf '%s\n' 'API_PORT=8080'
  } > .env
  printf '%s\n' '로컬 .env를 생성했습니다. 비밀번호는 화면에 출력하지 않았습니다.'
}

smoke() (
  [[ -f target/astral-api.jar ]] || fail '먼저 verify로 실행 파일을 만드세요.'
  command -v curl >/dev/null || fail 'curl이 필요합니다.'
  command -v python3 >/dev/null || fail 'Python 3가 필요합니다.'
  mkdir -p .cache harness/reports
  smoke_dir="$(mktemp -d "$api_root/.cache/smoke.XXXXXX")"
  java -jar target/astral-api.jar --spring.profiles.active=standalone --server.port=0 > "$smoke_dir/server.log" 2>&1 &
  smoke_pid=$!
  cleanup() {
    kill "$smoke_pid" 2>/dev/null || true
    wait "$smoke_pid" 2>/dev/null || true
  }
  trap cleanup EXIT
  local_port=''
  for ((attempt=0; attempt<120; attempt++)); do
    if ! kill -0 "$smoke_pid" 2>/dev/null; then
      tail -30 "$smoke_dir/server.log" >&2
      fail '새로 시작한 API 프로세스가 종료됐습니다.'
    fi
    local_port="$(sed -n 's/.*Tomcat started on port \([0-9][0-9]*\).*/\1/p' "$smoke_dir/server.log" | tail -1)"
    if [[ -n "$local_port" ]] && curl -fsS --connect-timeout 1 --max-time 3 "http://127.0.0.1:$local_port/actuator/health" > "$smoke_dir/health.json"; then
      break
    fi
    sleep 0.25
  done
  [[ -n "$local_port" ]] || fail "서버 준비 시간 초과. 로그: $smoke_dir/server.log"
  curl -fsS --connect-timeout 1 --max-time 3 "http://127.0.0.1:$local_port/actuator/health" > "$smoke_dir/health.json"
  curl -fsS --connect-timeout 1 --max-time 3 "http://127.0.0.1:$local_port/api/v1/system/status" > "$smoke_dir/status.json"
  curl -fsS --connect-timeout 1 --max-time 3 --get "http://127.0.0.1:$local_port/api/v1/sky" \
    --data-urlencode "at=2024-03-21T21:00:00+09:00" --data-urlencode "bodies=SUN" > "$smoke_dir/sky.json"
  curl -fsS --connect-timeout 1 --max-time 3 "http://127.0.0.1:$local_port/api/v1/charts/preview" \
    -H 'Content-Type: application/json' \
    --data '{"birthDate":"2024-03-21","birthTime":"21:00","timeZone":"Asia/Seoul"}' > "$smoke_dir/chart.json"
  curl -fsS --connect-timeout 1 --max-time 3 --get "http://127.0.0.1:$local_port/api/v1/sky/moon-phase" \
    --data-urlencode "at=2024-04-08T18:21:00Z" > "$smoke_dir/moon.json"
  curl -fsS --connect-timeout 1 --max-time 3 --get "http://127.0.0.1:$local_port/api/v1/sky/moon-phases" \
    --data-urlencode "startDate=2024-04-08" --data-urlencode "endDate=2024-04-09" \
    --data-urlencode "timeZone=Asia/Seoul" > "$smoke_dir/moon-phases.json"
  curl -fsS --connect-timeout 1 --max-time 3 --get "http://127.0.0.1:$local_port/api/v1/sky/zodiac-ingresses" \
    --data-urlencode "startDate=2024-03-20" --data-urlencode "endDate=2024-03-20" \
    --data-urlencode "bodies=SUN" > "$smoke_dir/zodiac-ingresses.json"
  curl -fsS --connect-timeout 1 --max-time 3 --get "http://127.0.0.1:$local_port/api/v1/sky/retrogrades" \
    --data-urlencode "startDate=2024-04-01" --data-urlencode "endDate=2024-04-25" > "$smoke_dir/retrogrades.json"
  curl -fsS --connect-timeout 1 --max-time 3 "http://127.0.0.1:$local_port/api/v1/charts/transits" \
    -H 'Content-Type: application/json' \
    --data '{"birthDate":"2024-03-21","birthTime":"21:00","timeZone":"Asia/Seoul","at":"2024-04-08T18:00:00Z"}' > "$smoke_dir/transits.json"
  curl -sS --connect-timeout 1 --max-time 3 "http://127.0.0.1:$local_port/api/v1/knowledge/release" \
    --output "$smoke_dir/knowledge.json" --write-out "%{http_code}" > "$smoke_dir/knowledge-status.txt"
  curl -fsS --connect-timeout 1 --max-time 3 -X POST "http://127.0.0.1:$local_port/api/v1/draw-sessions" > "$smoke_dir/draw-open.json"
  draw_id="$(python3 -c 'import json, sys, uuid; print(uuid.UUID(json.load(open(sys.argv[1]))["sessionId"]))' "$smoke_dir/draw-open.json")"
  draw_url="http://127.0.0.1:$local_port/api/v1/draw-sessions/$draw_id"
  curl -fsS --connect-timeout 1 --max-time 3 -X PUT "$draw_url/selection" \
    -H 'Content-Type: application/json' --data '{"position":17}' > "$smoke_dir/draw-selected.json"
  curl -fsS --connect-timeout 1 --max-time 3 "$draw_url" > "$smoke_dir/draw-read.json"
  reading_body="$(python3 -c 'import json, sys, uuid; print(json.dumps(dict(requestId=str(uuid.uuid4()), drawSessionId=sys.argv[1], at="2024-04-08T18:00:00Z")))' "$draw_id")"
  curl -sS --connect-timeout 1 --max-time 3 "http://127.0.0.1:$local_port/api/v1/readings" \
    -H "Content-Type: application/json" --data "$reading_body" --output "$smoke_dir/reading.json" \
    --write-out "%{http_code}" > "$smoke_dir/reading-status.txt"
  curl -fsS --connect-timeout 1 --max-time 3 -X POST "http://127.0.0.1:$local_port/api/v1/three-card-draw-sessions" > "$smoke_dir/spread-open.json"
  spread_id="$(python3 -c 'import json, sys, uuid; print(uuid.UUID(json.load(open(sys.argv[1]))["sessionId"]))' "$smoke_dir/spread-open.json")"
  spread_url="http://127.0.0.1:$local_port/api/v1/three-card-draw-sessions/$spread_id"
  curl -fsS --connect-timeout 1 --max-time 3 -X PUT "$spread_url/selection" \
    -H 'Content-Type: application/json' --data '{"positions":[42,5,17]}' > "$smoke_dir/spread-selected.json"
  curl -fsS --connect-timeout 1 --max-time 3 "$spread_url" > "$smoke_dir/spread-read.json"
  spread_body="$(python3 -c 'import json, sys, uuid; print(json.dumps(dict(requestId=str(uuid.uuid4()), drawSessionId=sys.argv[1], at="2024-04-08T18:00:00Z")))' "$spread_id")"
  curl -sS --connect-timeout 1 --max-time 3 "http://127.0.0.1:$local_port/api/v1/three-card-readings" \
    -H "Content-Type: application/json" --data "$spread_body" --output "$smoke_dir/spread-reading.json" \
    --write-out "%{http_code}" > "$smoke_dir/spread-reading-status.txt"
  python3 - "$smoke_dir" <<'PY'
import datetime
import json
from pathlib import Path
import sys

folder = Path(sys.argv[1])
health = json.loads((folder / 'health.json').read_text())
status = json.loads((folder / 'status.json').read_text())
sky = json.loads((folder / 'sky.json').read_text())
chart = json.loads((folder / 'chart.json').read_text())
moon = json.loads((folder / 'moon.json').read_text())
moon_calendar = json.loads((folder / 'moon-phases.json').read_text())
zodiac = json.loads((folder / 'zodiac-ingresses.json').read_text())
retrogrades = json.loads((folder / 'retrogrades.json').read_text())
transits = json.loads((folder / 'transits.json').read_text())
knowledge = json.loads((folder / 'knowledge.json').read_text())
knowledge_status = (folder / 'knowledge-status.txt').read_text()
draw_open = json.loads((folder / 'draw-open.json').read_text())
draw_selected = json.loads((folder / 'draw-selected.json').read_text())
draw_read = json.loads((folder / 'draw-read.json').read_text())
reading = json.loads((folder / 'reading.json').read_text())
reading_status = (folder / 'reading-status.txt').read_text()
spread_open = json.loads((folder / 'spread-open.json').read_text())
spread_selected = json.loads((folder / 'spread-selected.json').read_text())
spread_read = json.loads((folder / 'spread-read.json').read_text())
spread_reading = json.loads((folder / 'spread-reading.json').read_text())
spread_reading_status = (folder / 'spread-reading-status.txt').read_text()
expected = {
    'astronomy': 'PILOT_AVAILABLE', 'knowledge': 'NOT_LOADED',
    'reading': 'AWAITING_PUBLISHED_KNOWLEDGE', 'externalGenerativeAi': 'DISABLED',
}
if health.get('status') != 'UP' or status.get('stage') != 'SKY_PILOT' or status.get('capabilities') != expected:
    raise SystemExit('HTTP smoke 계약이 일치하지 않습니다.')
positions = sky.get('positions', [])
if (
    sky.get('at') != '2024-03-21T12:00:00Z'
    or sky.get('coverage', {}).get('coordinateFrame') != 'GEOCENTRIC_TRUE_ECLIPTIC_OF_DATE'
    or len(positions) != 1
    or positions[0].get('body') != 'SUN'
    or positions[0].get('provenance') != 'COMPUTED'
    or abs(positions[0]['longitudeDeg'] - 1.3610261) > 1 / 60
):
    raise SystemExit('패키징한 API의 천체 조회 응답이 일치하지 않습니다.')
if (
    chart.get('timePrecision') != 'MINUTE'
    or chart.get('utcOffset') != '+09:00'
    or chart.get('at') != sky['at']
    or chart.get('coverage') != sky['coverage']
    or len(chart.get('positions', [])) != 3
    or chart['positions'][0] != positions[0]
):
    raise SystemExit('패키징한 API의 출생 차트 응답이 일치하지 않습니다.')
if moon.get('phase') != 'NEW_MOON' or not 0 <= moon.get('illuminatedFraction', -1) < 0.001:
    raise SystemExit('패키징한 API의 달 위상 응답이 일치하지 않습니다.')
events = moon_calendar.get('events', [])
if (
    moon_calendar.get('timeZone') != 'Asia/Seoul'
    or moon_calendar.get('timeWindows') != [{
        'fromInclusive': '2024-04-07T15:00:00Z', 'toExclusive': '2024-04-09T15:00:00Z',
    }]
    or len(events) != 1
    or events[0].get('phase') != 'NEW_MOON'
    or events[0].get('localDate') != '2024-04-09'
):
    raise SystemExit('패키징한 API의 달 위상 캘린더 응답이 일치하지 않습니다.')
if [(event.get('body'), event.get('fromSign'), event.get('toSign'), event.get('direction'))
    for event in zodiac.get('events', [])] != [('SUN', 'PISCES', 'ARIES', 'DIRECT')]:
    raise SystemExit('패키징한 API의 별자리 진입 응답이 일치하지 않습니다.')
stations = retrogrades.get('events', [])
if (
    retrogrades.get('body') != 'MERCURY'
    or [station.get('type') for station in stations] != ['RETROGRADE_START', 'RETROGRADE_END']
    or retrogrades.get('retrogradeWindows') != [{
        'fromInclusive': stations[0]['at'], 'toExclusive': stations[1]['at'],
    }]
):
    raise SystemExit('패키징한 API의 역행 일정 응답이 일치하지 않습니다.')
if (
    transits.get('birthAt') != chart['at']
    or transits.get('ruleSet') != 'MAJOR_LONGITUDE_ASPECTS_V1'
    or transits.get('maxOrbDeg') != 3
    or len(transits.get('matches', [])) != 4
):
    raise SystemExit('패키징한 API의 트랜짓 응답이 일치하지 않습니다.')
if knowledge_status != '404' or knowledge.get('code') != 'NO_PUBLISHED_KNOWLEDGE':
    raise SystemExit('패키징한 API의 발행 지식 미등록 상태가 일치하지 않습니다.')
if (
    draw_open.get('state') != 'OPEN'
    or draw_open.get('positionCount') != 78
    or draw_open.get('selection') is not None
    or 'layout' in draw_open
    or draw_selected.get('state') != 'SELECTED'
    or draw_selected.get('selection', {}).get('position') != 17
    or draw_selected != draw_read
):
    raise SystemExit('패키징한 API의 타로 선택 응답이 일치하지 않습니다.')
if reading_status != '503' or reading.get('code') != 'NO_PUBLISHED_KNOWLEDGE':
    raise SystemExit('패키징한 API의 리딩 발행 대기 응답이 일치하지 않습니다.')
selections = spread_selected.get('selections', [])
if (
    spread_open.get('state') != 'OPEN'
    or spread_open.get('positionCount') != 78
    or spread_open.get('selections') != []
    or 'layout' in spread_open
    or spread_selected.get('state') != 'SELECTED'
    or spread_selected.get('spread') != 'PAST_PRESENT_NEXT_STEP'
    or [item.get('spreadPosition') for item in selections] != ['PAST', 'PRESENT', 'NEXT_STEP']
    or [item['card']['position'] for item in selections] != [42, 5, 17]
    or len({item['card']['cardId'] for item in selections}) != 3
    or spread_selected != spread_read
):
    raise SystemExit('패키징한 API의 3장 타로 선택 응답이 일치하지 않습니다.')
if spread_reading_status != '503' or spread_reading.get('code') != 'NO_PUBLISHED_KNOWLEDGE':
    raise SystemExit('패키징한 API의 3장 리딩 발행 대기 응답이 일치하지 않습니다.')
report = {
    'checkedAtUtc': datetime.datetime.now(datetime.timezone.utc).isoformat(),
    'result': 'PASS', 'scope': 'PACKAGED_STANDALONE_HTTP_ONLY',
    'scientificAccuracyValidated': False, 'health': health, 'system': status, 'sky': sky, 'chart': chart,
    'moonPhase': moon, 'moonCalendar': moon_calendar, 'zodiacIngresses': zodiac, 'retrogrades': retrogrades,
    'transits': transits, 'knowledge': knowledge,
    'tarotDraw': draw_selected,
    'reading': reading, 'threeCardDraw': spread_selected, 'threeCardReading': spread_reading,
}
Path('harness/reports/smoke.json').write_text(json.dumps(report, ensure_ascii=False, indent=2) + '\n')
print('Packaged HTTP smoke: PASS')
PY
)

action="${1:-help}"
if [[ $# -gt 0 ]]; then shift; fi
case "$action" in
  doctor) doctor ;;
  init) init_env ;;
  verify) exec ./mvnw -B -ntp verify "$@" ;;
  verify-db)
    command -v docker >/dev/null && docker info >/dev/null 2>&1 || fail 'Docker를 먼저 시작하세요. DB 검증을 건너뛰지 않았습니다.'
    exec ./mvnw -B -ntp -Pwith-db verify "$@"
    ;;
  run) exec ./mvnw -B -ntp spring-boot:run -Dspring-boot.run.profiles=standalone "$@" ;;
  run-mysql)
    load_local_env
    exec ./mvnw -B -ntp spring-boot:run -Dspring-boot.run.profiles=mysql "$@"
    ;;
  db-up)
    load_local_env
    exec docker compose --env-file .env up -d --wait --wait-timeout 180 mysql
    ;;
  db-stop) exec docker compose stop mysql ;;
  smoke) smoke ;;
  check-fortune-knowledge)
    [[ $# -ge 1 && -f "$1" ]] || fail '사용법: ./scripts/harness.sh check-fortune-knowledge <릴리스 JSON> [Maven 옵션]'
    candidate_path="$1"
    shift
    exec ./mvnw -B -ntp "$@" -Dtest=FortuneKnowledgeCandidateCheck "-Dstararchive.knowledge.candidate=$candidate_path" test
    ;;
  demo-reading) exec ./mvnw -B -ntp "$@" -Dtest=ReadingDemoTest -Dstararchive.harness.demo-report=true test ;;
  *)
    printf '%s\n' 'Usage: ./scripts/harness.sh {doctor|init|verify|verify-db|run|run-mysql|db-up|db-stop|smoke|demo-reading|check-fortune-knowledge}'
    [[ "$action" == help ]] || exit 2
    ;;
esac
