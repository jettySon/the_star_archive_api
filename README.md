# The Star Archive API

The Star Archive는 출생 시점의 천체 정보와 사용자가 뽑은 타로 카드를 바탕으로 해석의 근거와 자기 성찰 질문을 제시하는 프로젝트입니다. 이 저장소는 Java 백엔드를 다룹니다. 천체 위치는 별도의 계산 모듈에서 얻고, 카드와 점성술 해설은 출처와 버전이 있는 규칙으로 적용하도록 설계했습니다. 리딩은 버전이 있는 규칙과 한국어 템플릿으로 로컬에서 생성합니다.

**타로 선택과 천체 근거를 연결하는 리딩 엔진을 제공합니다.** 1900~2050년의 태양·달·수성 좌표를 로컬로 계산하고, 요청한 경우 금성·화성을 조회합니다. 출생 시각 미상에는 날짜별 좌표 범위를 제공합니다. 지식 데이터는 발행 상태와 검토 기록, 체크섬을 확인해 조회합니다.

[별도서관 초기 기획](https://jettyson.github.io/posts/star-archive-design/)에서는 천체 정보와 타로를 함께 읽도록 설계한 이유를, [개발 하네스 적용 예제](https://jettyson.github.io/posts/star-archive-harness/)에서는 API 계약을 자동으로 검증하는 방법을 설명합니다.

## 설계와 구현

| 구성 | 구현 내용 |
| --- | --- |
| 도메인 경계 | 순수 Java 도메인과 입출력 인터페이스인 포트를 HTTP·DB 어댑터에서 분리했습니다. ArchUnit으로 의존성 방향을 검사합니다. |
| 천체와 지식 계약 | 천체의 시각·좌표·출처를 표현하는 값 객체와 천체 위치·발행 지식을 조회하기 위한 포트 정의를 마련했습니다. |
| 천체 조회 | 날짜 기준 황도 좌표와 계산 버전·지원 범위를 반환합니다. JPL Horizons 기준 태양·달·수성 84개 표본에서 황경, 금성·화성 48개 표본에서 황경·황위 오차가 각각 1각분 이내였습니다. [좌표 기준과 검증 결과](docs/decisions/0003-sky-api-pilot.md) |
| 출생 차트 미리보기 | IANA 지역 시간대의 역사적 오프셋과 서머타임을 반영합니다. 시각 미상은 현지 날짜의 UTC 구간과 좌표 표본 범위로 표현합니다. [시각 처리 기준](docs/decisions/0004-chart-preview.md) |
| 달 위상·트랜짓 | 달의 황경 위상과 조명 비율, 날짜 범위의 주요 위상 일정을 계산합니다. 출생 천체와 조회 시점 천체 간 주요 각도는 실제 각거리와 허용 오차를 함께 반환합니다. [계산 기준과 검증](docs/decisions/0005-lunar-phase-and-transits.md) |
| 지식 릴리스 | MySQL에 발행된 지정 버전의 파일을 검증해 출처·판본·상황 정책과 함께 조회합니다. [릴리스 읽기 계약](docs/decisions/0006-knowledge-release-read.md) |
| 1장 타로 선택 | 뒷면 위치를 한 장 고르면 버전이 고정된 덱에서 카드 ID와 방향을 반환합니다. 다시 조회하거나 같은 위치를 요청하면 결과가 유지됩니다. [선택과 만료 정책](docs/decisions/0007-one-card-draw.md) |
| 3장 타로 선택·리딩 | 서로 다른 세 위치를 선택한 순서대로 과거의 배경·현재의 초점·다음 행동에 연결하고 리딩을 재조회합니다. [3장 스프레드 계약](docs/decisions/0009-three-card-reading.md) |
| 운세별 상세 리딩 | 오늘 1장, 2027 신년 3장, 총운 5장을 유형별로 해석합니다. [연동 계약](docs/decisions/0010-fortune-readings.md) · [가상 응답](docs/examples/fortune-readings.md) |
| 자체 리딩 엔진 | 확정 카드, 승인된 지식, 달 위상과 트랜짓을 연결해 근거별 문장과 성찰 질문을 생성합니다. [엔진 규칙과 예시](docs/decisions/0008-reading-engine.md) |
| 데이터베이스 | MySQL과 Flyway로 지식 릴리스의 버전·상태·체크섬을 관리할 등록부를 만들었습니다. |
| 개발 하네스 | 합성 테스트 데이터, HTTP 계약 검사, 실제 MySQL 통합 테스트, 빌드 결과물의 실행 검사를 하나의 스크립트에서 실행합니다. |

**기술 스택** · Java 21 · Spring Boot · Maven Wrapper · Astronomy Engine JVM · MySQL 8.4 LTS · Flyway · JUnit · ArchUnit · Testcontainers

## 로컬 실행

JDK 21과 Bash가 필요합니다. 첫 빌드에서 Maven Wrapper가 Maven과 빌드 의존성을 다운로드합니다.

```sh
./scripts/harness.sh run
```

| 요청 | 응답 |
| --- | --- |
| `GET http://127.0.0.1:8080/actuator/health` | 애플리케이션 상태 |
| `GET http://127.0.0.1:8080/api/v1/system/status` | 구현 단계와 기능별 준비 상태 |
| `GET /api/v1/sky?at=2024-03-21T12:00:00Z` | 기본 태양·달·수성의 지구 중심 황경·황위. `bodies`에 금성·화성 선택 가능 |
| `POST /api/v1/charts/preview` | 현지 출생 시각 또는 날짜만으로 계산한 차트 미리보기. `bodies` 배열 선택 가능 |
| `GET /api/v1/sky/moon-phase?at=2024-04-08T18:21:00Z` | 달 위상과 조명 비율 |
| `GET /api/v1/sky/moon-phases?startDate=2024-04-01&endDate=2024-04-30&timeZone=Asia/Seoul` | 지정한 현지 날짜 범위의 삭·상현·보름·하현 일정 |
| `GET /api/v1/sky/zodiac-ingresses?startDate=2024-08-01&endDate=2024-08-31&bodies=MERCURY` | 태양·달·수성의 열대황도 12궁 진입과 방향 |
| `GET /api/v1/sky/retrogrades?startDate=2024-04-01&endDate=2024-04-30` | 수성 역행 시작·종료와 조회 기간에 포함되는 역행 구간 |
| `POST /api/v1/charts/transits` | 출생 차트와 조회 시점 사이의 주요 각도 |
| `GET /api/v1/knowledge/release` | 활성화된 발행 지식과 출처 |
| `POST /api/v1/draw-sessions` | 뒷면 카드 78장의 선택 세션 생성 |
| `PUT /api/v1/draw-sessions/{sessionId}/selection` | `{"position":17}`로 뒷면 한 장 선택 |
| `GET /api/v1/draw-sessions/{sessionId}` | 세션 및 확정 결과 재조회 |
| `POST /api/v1/readings` | 확정 카드에서 근거가 있는 리딩 생성 |
| `GET /api/v1/readings/{readingId}` | 저장된 리딩 스냅샷 재조회 |
| `POST /api/v1/three-card-draw-sessions` | 3장 선택 세션 생성 |
| `PUT /api/v1/three-card-draw-sessions/{sessionId}/selection` | `{"positions":[42,5,17]}`로 세 장을 순서대로 확정 |
| `GET /api/v1/three-card-draw-sessions/{sessionId}` | 3장 세션과 선택 결과 재조회 |
| `POST /api/v1/three-card-readings` | 카드 위치별 3장 리딩 생성 |
| `GET /api/v1/three-card-readings/{readingId}` | 저장된 3장 스냅샷 재조회 |
| `POST /api/v1/fortune-draw-sessions` | 운세 유형에 맞춰 카드 선택 세션 생성 |
| `PUT /api/v1/fortune-draw-sessions/{sessionId}/selection` | 카드 선택 순서 확정 |
| `GET /api/v1/fortune-draw-sessions/{sessionId}` | 운세별 카드 세션과 선택 결과 재조회 |
| `POST /api/v1/fortune-readings` | 출생 천체 근거와 선택 카드로 상세 리딩 생성 |
| `GET /api/v1/fortune-readings/{readingId}` | 상세 리딩 스냅샷 재조회 |

```sh
curl -G http://127.0.0.1:8080/api/v1/sky \
  --data-urlencode "at=2024-03-21T21:00:00+09:00" \
  --data-urlencode "bodies=SUN" --data-urlencode "bodies=MOON"
```

```sh
curl -sS http://127.0.0.1:8080/api/v1/charts/preview \
  -H 'Content-Type: application/json' \
  --data '{"birthDate":"2024-03-21","birthTime":"21:00","timeZone":"Asia/Seoul"}'
```

기본 모드는 DB 없이 실행되며 타로 선택 세션을 실행 중 메모리에 보관합니다. MySQL 모드는 유효 기간 내 선택 결과를 서버 재시작 후에도 조회할 수 있습니다. 로컬 MySQL을 사용하려면 Docker를 시작한 뒤 아래 명령을 실행합니다. `init`은 최초 한 번 실행하며, 개발용 MySQL은 `db-stop`으로 중지할 수 있습니다.

```sh
./scripts/harness.sh init
./scripts/harness.sh db-up
./scripts/harness.sh run-mysql
```

## 1장 리딩 데모

```sh
./scripts/harness.sh demo-reading
```

가상 질문과 출생 시각, 데모 전용 합성 지식으로 임시 로컬 API를 띄웁니다. 17번 위치를 선택해 리딩을 생성하고, 재조회와 같은 요청의 재시도가 최초 결과와 일치하는지 확인합니다. 카드와 정·역 방향은 셔플에 따라 달라집니다. 성공한 실행의 선택 결과와 리딩 응답은 Git에서 제외되는 `harness/reports/reading-demo.json`에 저장합니다. Java 21과 Maven 빌드 의존성으로 실행합니다. [데모 검증 범위](docs/verification.md#1장-리딩-데모)

## 검증

| 명령 | 검증 범위 |
| --- | --- |
| `./scripts/harness.sh verify` | 패키지 경계, 좌표 자료 형식, JPL 황경 비교, HTTP 계약, 실행 파일 빌드 |
| `./scripts/harness.sh verify-db` | 기본 검사와 격리된 실제 MySQL의 마이그레이션, UTC·문자 인코딩, 데이터 제약 |
| `./scripts/harness.sh smoke` | 빌드한 실행 파일을 임시 포트에서 시작해 HTTP 응답 확인. curl과 Python 3 필요 |

Maven 의존성을 받은 뒤에는 `./scripts/harness.sh verify --offline`으로 고정된 JPL 자료를 이용해 비교를 재현할 수 있습니다.

[아키텍처](docs/architecture.md) · [HTTP 계약](docs/api-contract.yaml) · [검증 안내](docs/verification.md) · [하네스 구조](harness/README.md)
