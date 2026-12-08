# 외부 도구와 라이선스

Maven Wrapper 스크립트는 Apache Maven Wrapper 3.3.4에서 생성했으며 스크립트의 Apache License 고지를 보존한다. [공식 라이선스](https://maven.apache.org/tools/wrapper/license.html)

Spring Boot·Maven·Flyway·MySQL Connector/J·MySQL Docker 이미지·JUnit·ArchUnit·Testcontainers는 각 프로젝트의 라이선스를 따른다. 이 파일은 제품 배포 시 필요한 전체 라이선스 검토를 대신하지 않는다. Maven 의존성 목록은 `./mvnw dependency:tree`로 확인한다.

Astronomy Engine JVM 2.1.19는 MIT 라이선스이며 천체 조회에 사용한다. 배포 JAR의 `META-INF/licenses/astronomy-engine.txt`에 라이선스와 저작권 고지를 포함한다. [라이선스와 저작권 고지](https://github.com/cosinekitty/astronomy/blob/v2.1.19/LICENSE)

회귀 검사의 천체 좌표와 달 조명 기준은 NASA/JPL Horizons에서, 주요 달 위상 시각은 미국 해군천문대 Astronomical Applications Department에서 취득했다. 요청 조건, 출처, 응답 원본을 함께 보존한다. [JPL Horizons](https://ssd.jpl.nasa.gov/horizons/) · [USNO 주요 달 위상](https://aa.usno.navy.mil/data/MoonPhases) · [기준 자료](harness/reference/README.md)
