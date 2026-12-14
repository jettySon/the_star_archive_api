# 검증 명령과 완료 조건

작업 디렉터리는 항상 `api`다. Maven 3.9.11은 Wrapper가 준비한다. Java 21을 사용한다.

| 변경 | 필요한 명령 | 확인할 결과 |
| --- | --- | --- |
| Java·포트·패키지·fixture | `./scripts/harness.sh verify` | 컴파일·아키텍처·fixture·HTTP 통과, jar 생성 |
| 좌표 계산·기준 자료 | `./scripts/harness.sh verify --offline` | 의존성 준비 후 원본 해시와 표본을 확인하고 황경·황위의 적용 기준을 검사한다. [검증 범위](decisions/0003-sky-api-pilot.md) |
| 달 위상·트랜짓 | `./scripts/harness.sh verify --offline` | USNO·JPL 기준 자료, 각거리와 허용 오차 경계 검사 |
| 달 위상 캘린더 | `./scripts/harness.sh verify --offline` 및 `smoke` | USNO 시각 24개 대조, 현지 날짜 경계, 빈 일정, 조회 제한과 패키지 HTTP 응답 |
| 별자리 진입·역행 캘린더 | `./scripts/harness.sh verify --offline` 및 `smoke` | JPL 황경 표본으로 얻은 진입·정지점 5개, 0° 경계, 역행 중 이전 궁 진입, 조회 범위에 맞춘 역행 구간 |
| 발행 지식 조회 | `./scripts/harness.sh verify-db --offline` | 임시 MySQL의 발행 전후·폐기·손상 파일 HTTP 계약. 테스트 자료는 합성 데이터다. |
| 1장 타로 선택 | `./scripts/harness.sh verify-db --offline` | 메모리·MySQL 세션, 유효 기간, 재시도, 동시 확정, 고정 덱 검증 |
| 3장 타로 선택·리딩 | `./scripts/harness.sh verify-db --offline` | 순서 고정, 중복 거절, 동시 확정과 만료, 카드·방향·위치별 해석 및 스냅샷 재조회 |
| 운세별 상세 리딩 | `./scripts/harness.sh verify` 및 `verify-db` | 유형별 1·3·5장과 선택 순서, KST 경계와 달 위상, 신년·총운의 요청일 독립성, 발행 지식 적용과 재조회. [가상 사례](examples/fortune-readings.md) |
| 자체 리딩 엔진 | `./scripts/harness.sh verify-db --offline` | 결정형 결과, 근거 연결, 동시 재시도, 만료, 발행 지식의 통합 조회 |
| SQL·DB·Flyway·드라이버 | `./scripts/harness.sh verify-db` | 위 검사와 실제 MySQL 통합 검사 통과 |
| 실행 설정·패키징·스크립트 | verify 후 `./scripts/harness.sh smoke` | 만든 jar의 상태, 천체 조회, 차트 미리보기, 달 위상, 트랜짓, 타로 선택과 리딩의 발행 대기 HTTP 계약 통과, 시작한 프로세스 종료 |
| 로컬 compose | `db-up`, `run-mysql` | 해당 DB health와 Flyway 적용 확인 |
| 문서 | 링크·명령·현재 상태 대조 | 미구현 기능을 완료로 표시하지 않음 |

## 1장 리딩 데모

`./scripts/harness.sh demo-reading`은 테스트용 임시 포트에서 실제 HTTP로 카드를 선택해 리딩을 확인한다. Maven 의존성을 이미 준비했다면 `./scripts/harness.sh demo-reading --offline`을 사용할 수 있다.

1. 데모 지식이 연결된 API에서 78장 선택 세션을 생성하고 17번 위치를 선택한다. 선택을 재조회해 카드와 방향이 동일한지 확인한다.
2. 가상 출생 시각과 질문을 넘겨 리딩을 생성한다. 카드·방향, 자동 주제, 지식 버전과 체크섬, 출처와 실제 계산된 트랜짓에 연결된 근거를 검증한다.
3. 리딩을 재조회하고 같은 요청을 다시 보내 두 응답이 최초 스냅샷과 일치하는지 확인한다. 검증에 성공하면 `Reading demo: PASS`를 출력하고 `harness/reports/reading-demo.json`에 마지막 성공 결과를 기록한다.

테스트에서 카드 78장의 양쪽 방향에 데모용 공통 문장을 공급한다. 합성 지식은 테스트 클래스패스에만 있고 데이터베이스나 승인 지식이 필요 없다. `smoke`는 기본 서버에서 발행 지식이 없는 경우의 별도 HTTP 계약을 검증한다.

## 전체 덱 지식 후보 검증

아티팩트 파일을 명시하면 기존 발행 검증기를 먼저 실행하고 임시 HTTP 서버로 오늘·신년·총운 각각에서 78장 정·역방향을 확인한다. 로컬 보고서에는 후보의 버전 및 SHA-256, 발행 검증 결과, 상황 정책 집계와 운세별 응답 예시가 기록된다.

```bash
./scripts/harness.sh check-fortune-knowledge /path/to/deck-release.json
```

기본 모드는 승인 대기 후보가 발행 검증에서 차단되는 것을 확인한다. 같은 파일의 문구를 테스트 클래스패스에 주입해 응답을 대조하며 MySQL 등록부에 쓰지 않는다. 승인 기록을 갖춘 파일은 `-Dstararchive.knowledge.expected-gate=approved`를 추가해 실제 발행 검증기의 통과를 요구할 수 있다. 검토표의 체크섬과 비교하려면 `-Dstararchive.knowledge.expected-sha256=<sha256>`을 지정한다. 결과는 Git에서 제외되는 `harness/reports/fortune-knowledge/`에 남는다.

Surefire는 `*Test`를, 명시적 with-db 프로필의 Failsafe는 `*IT`를 실행한다. 테스트가 하나도 없으면 실패한다. MySQL 테스트는 Docker 미실행을 성공 또는 skip으로 숨기지 않는다.

JUnit/Failsafe 결과는 `target/surefire-reports`, `target/failsafe-reports`에 생성된다. 패키징 smoke 결과는 `harness/reports/smoke.json`, 실행 로그는 `.cache/smoke.*`에 남는다. 이 파일들은 Git에 넣지 않는다.

MySQL 통합 검증은 Flyway V1~V4 적용과 검증, 빈 등록부, UTC 세션, utf8mb4, 한국어·이모지 왕복, 상태·발행 해시 제약을 확인한다. 지식 발행의 전체 업무 규칙이 구현됐다는 의미는 아니다.

검증 결과에는 명령·날짜·결과·확인 범위를 기록한다. 개발 중 확인한 상세 결과와 후속 작업은 `.local/`의 실행 계획에 남긴다.
