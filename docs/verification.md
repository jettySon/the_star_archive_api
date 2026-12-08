# 검증 명령과 완료 조건

작업 디렉터리는 항상 `api`다. Maven 3.9.11은 Wrapper가 준비한다. Java 21을 사용한다.

| 변경 | 필요한 명령 | 확인할 결과 |
| --- | --- | --- |
| Java·포트·패키지·fixture | `./scripts/harness.sh verify` | 컴파일·아키텍처·fixture·HTTP 통과, jar 생성 |
| 좌표 계산·기준 자료 | `./scripts/harness.sh verify --offline` | 의존성 준비 후 원본 해시, 표본, 황경 허용 오차 검사. [검증 범위](decisions/0003-sky-api-pilot.md) |
| 달 위상·트랜짓 | `./scripts/harness.sh verify --offline` | USNO·JPL 기준 자료, 각거리와 허용 오차 경계 검사 |
| 발행 지식 조회 | `./scripts/harness.sh verify-db --offline` | 임시 MySQL의 발행 전후·폐기·손상 파일 HTTP 계약. 테스트 자료는 합성 데이터다. |
| 1장 타로 선택 | `./scripts/harness.sh verify-db --offline` | 메모리·MySQL 세션, 유효 기간, 재시도, 동시 확정, 고정 덱 검증 |
| 자체 리딩 엔진 | `./scripts/harness.sh verify-db --offline` | 결정형 결과, 근거 연결, 동시 재시도, 만료, 발행 지식의 통합 조회 |
| SQL·DB·Flyway·드라이버 | `./scripts/harness.sh verify-db` | 위 검사와 실제 MySQL 통합 검사 통과 |
| 실행 설정·패키징·스크립트 | verify 후 `./scripts/harness.sh smoke` | 만든 jar의 상태, 천체 조회, 차트 미리보기, 달 위상, 트랜짓, 타로 선택과 리딩의 발행 대기 HTTP 계약 통과, 시작한 프로세스 종료 |
| 로컬 compose | `db-up`, `run-mysql` | 해당 DB health와 Flyway 적용 확인 |
| 문서 | 링크·명령·현재 상태 대조 | 미구현 기능을 완료로 표시하지 않음 |

Surefire는 `*Test`를, 명시적 with-db 프로필의 Failsafe는 `*IT`를 실행한다. 테스트가 하나도 없으면 실패한다. MySQL 테스트는 Docker 미실행을 성공 또는 skip으로 숨기지 않는다.

JUnit/Failsafe 결과는 `target/surefire-reports`, `target/failsafe-reports`에 생성된다. 패키징 smoke 결과는 `harness/reports/smoke.json`, 실행 로그는 `.cache/smoke.*`에 남는다. 이 파일들은 Git에 넣지 않는다.

MySQL 통합 검증은 Flyway V1·V2 적용과 검증, 빈 등록부, UTC 세션, utf8mb4, 한국어·이모지 왕복, 상태·발행 해시 제약을 확인한다. 지식 발행의 전체 업무 규칙이 구현됐다는 의미는 아니다.

검증 결과에는 명령·날짜·결과·확인 범위를 기록한다. 개발 중 확인한 상세 결과와 후속 작업은 `.local/`의 실행 계획에 남긴다.
