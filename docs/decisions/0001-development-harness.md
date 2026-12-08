# 0001 로컬 API와 개발 하네스

상태: 채택 · 날짜: 2026-12-08

Java 21, Spring Boot 3.5.16, Maven 3.9.11 Wrapper를 고정한다. Spring Boot 3.5 공식 요구사항과 기존 설계의 Java 기반을 사용한다. Java 및 라이브러리 패치 갱신은 이후 의존성 업데이트 작업에서 검증한다.

초기에는 하나의 Maven 프로젝트 안에서 ports/adapters 경계를 ArchUnit으로 확인한다. 서비스나 빌드 모듈을 여러 개로 나누는 운영 부담을 추가하지 않는다.

DB 없이 실행하는 기본 모드와 실제 MySQL 모드를 분리한다. MySQL은 8.4 LTS의 고정 버전을 사용하고, Flyway만 스키마를 변경한다. DB 검증에 H2를 사용하지 않는다.

환경 구축 단계의 실행 경로는 천체 라이브러리 없이 구성한다. 후속 검증의 테스트 의존성은 [별도 결정](0002-ephemeris-validation.md)에 기록한다. 좌표·정확도 검증 전에 합성 구현을 실제 엔진처럼 서비스하는 일을 방지한다. 지식 데이터와 추론 엔진도 아직 연결하지 않는다.

개발 하네스는 단일 셸 진입점, Maven 검사, 로컬 fixture, 독립 기준 자료의 등록 조건, 작업 계획과 실행 기록으로 구성한다. 외부 생성형 AI SDK는 기본 빌드에서 금지한다. SDK 금지는 임의 HTTP 호출을 모두 탐지하는 보안 장치가 아니므로 어댑터 변경 검토도 필요하다.

참고:

- [Spring Boot 3.5 요구사항](https://docs.spring.io/spring-boot/3.5/system-requirements.html)
- [Maven Wrapper](https://maven.apache.org/tools/wrapper/)
- [ArchUnit](https://www.archunit.org/userguide/html/000_Index.html)
- [Testcontainers MySQL](https://java.testcontainers.org/modules/databases/mysql/)
- [MySQL 8.4 릴리스](https://dev.mysql.com/doc/relnotes/mysql/8.4/en/)
