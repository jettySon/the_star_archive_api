# 개발 하네스

하네스는 작업 규칙 → 계약·계획 → 코드·fixture → 검증 명령 → 결과 기록의 반복 구조다.

| 위치 | 용도 |
| --- | --- |
| `../AGENTS.md` | 작업의 입구와 지켜야 할 경계 |
| `../docs` | 아키텍처·계약·검증 방법 |
| `../.local` | 내부 계획·작업 기록·비공개 참조, Git 제외 |
| `fixtures` | 고정된 구조·예외 경로 검사 입력 |
| `reference` | JPL 기준 원본, 요청 조건 및 해시 |
| `../src/test/java` | 아키텍처·HTTP·fixture·JPL 좌표·MySQL 검사 |
| `../scripts/harness.sh` | 실행·검증의 단일 진입점 |
| `reports` | 실행 중 생성한 로컬 결과, Git 제외 |

현재 fixture의 태양 황경 123.456도는 임의의 합성값이다. 특정 날짜의 실제 태양 위치가 아니다. 이 자료는 `SYNTHETIC`, `DATA_CONTRACT_ONLY`, `independentReference=false`로 표시한다. 이 값을 맞췄다고 JPL과 일치하거나 천체 정확도가 검증됐다고 말하지 않는다.

FixtureContractTest는 manifest의 고유 ID·경로·내용 일치와 합성 자료 표시를 확인한다. 이 manifest의 집계 대상은 `fixtures/` 카탈로그다. 독립 기준 자료는 별도 `reference/` 카탈로그에서 관리한다.

`verify`는 네트워크 없이 서비스 로직을 검증하도록 구성하며, 최초 빌드 의존성 다운로드는 필요할 수 있다. `verify-db`는 Docker 이미지가 없으면 다운로드한 뒤 임시 MySQL을 사용한다. H2나 개발 DB로 대체하지 않는다. CI도 동일한 verify-db와 smoke를 실행한다.

`demo-reading`은 가상 출생 정보와 합성 지식을 사용해 카드 선택, 리딩 생성, 스냅샷 재조회·재시도를 검증한다. 데모의 체크섬은 테스트용 지식 본문으로 계산하고, 성공 결과를 `reports/reading-demo.json`에 기록한다. [실행과 검증 범위](../docs/verification.md#1장-리딩-데모)

HorizonsAccuracyTest는 고정 응답의 해시와 표본 수를 확인하고 천체별 오차를 출력한다. [기준 자료와 검증 범위](reference/README.md)
