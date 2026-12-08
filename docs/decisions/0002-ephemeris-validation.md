# 0002 Astronomy Engine JVM 후보 검증

**결정일** 2026-12-08 · **결정** 천체 위치 API의 구현 후보로 채택

Java 21에서 Astronomy Engine JVM 2.1.19(MIT)를 Maven 테스트 의존성으로 고정한다. GitHub의 `v2.1.19` 배포 안내에 따라 JitPack의 `io.github.cosinekitty:astronomy:2.1.19`를 사용한다. 기준 비교의 입력과 결과는 테스트에서 사용한다. 후속 위치 API의 초기 검증 대상은 1900~2050년 태양·달·수성의 지구 중심 황경이다. 이 시기 전체를 공개 지원 범위로 확정하려면 경계와 중간 시각에 표본을 더하고 시간계 처리 정책을 확정해야 한다. [JVM 배포 안내](https://github.com/cosinekitty/astronomy/blob/v2.1.19/source/kotlin/README.md) · [MIT 라이선스](https://github.com/cosinekitty/astronomy/blob/v2.1.19/LICENSE)

이 기록은 후보를 평가한 시점의 결정이다. 실행 경로 채택과 추가 검증은 [천체 조회 API 결정](0003-sky-api-pilot.md)에 기록했다.

## 비교 기준

- JPL Horizons 관측자 표, 대상 ID 10·301·199, 지구 중심 `500@399`, 그레고리력, `TIME_TYPE=UT`, 대기 굴절 없음, 출력량 30(TDB−UT)과 31(날짜 기준 겉보기 황경·황위)을 사용했다. JPL 응답 서명은 API 1.2, 기준 천체력은 DE441이다. [JPL Horizons 매뉴얼](https://ssd.jpl.nasa.gov/horizons/manual.html) · [원본과 요청 기록](../../harness/reference/horizons/)
- Java는 `Time.fromMillisecondsSince1970`으로 시각을 넣고 `geoVector(..., Aberration.Corrected)`의 결과를 `equatorialToEcliptic`으로 변환했다. 라이브러리의 달 분기는 `geoMoon`을 사용한다. JPL의 중력에 의한 빛의 굴절 등 보정과 세차·장동 구현 차이도 오차에 반영된다. [고정 버전 소스](https://github.com/cosinekitty/astronomy/blob/v2.1.19/source/kotlin/src/main/kotlin/io/github/cosinekitty/astronomy/astronomy.kt)
- 황경은 360°를 주기로 가장 짧은 각거리로 비교했다. 12개 시각은 과거, 현재 부근, 미래를 포함하며 태양이 0°를 지나는 춘분 전후 표본을 포함한다. 황경의 목표는 표본별 60각초(1각분)이며 황위는 오차를 기록했다.
- Horizons는 1962년 이전에는 UT1을 사용하고 이후에는 UTC를 사용한다. 라이브러리의 기본 UT→TT 근사와 JPL의 장기 미래 윤초 가정에는 차이가 있다. 원인 분석을 위해 JPL의 TDB−UT를 사용해 계산 시각을 맞춘 결과도 병기했다. 이 진단에서는 TT와 TDB의 밀리초 수준 차이를 근사했다. [JPL 시간계 설명](https://ssd.jpl.nasa.gov/horizons/manual.html)

## 측정 결과

단위는 각초다. 각 행은 12개 표본을 요약한다.

| 천체 | 기본 황경 오차 중앙값 | 기본 황경 오차 최대 | 기본 황위 오차 최대 | 시각을 맞춘 황경 오차 최대 |
| --- | ---: | ---: | ---: | ---: |
| 태양 | 0.352 | 4.899 | 0.941 | 1.909 |
| 달 | 2.004 | 83.966 | 6.351 | 2.971 |
| 수성 | 2.484 | 9.103 | 1.793 | 7.940 |

기본 비교에서 36개 중 35개가 60각초 이내였다. 2100-12-31 12:00의 달은 라이브러리 TT−UT가 205.005초, JPL TDB−UT가 69.184초였다. 이 차이를 반영하면 해당 황경 오차가 83.966각초에서 1.386각초로 줄었다.

`verify`는 2050년까지 확보한 30개 표본에서 기본 황경 60각초 이내를 검사한다. 2075년과 2100년의 6개 표본에서는 기본 오차를 진단으로 출력한다. 시간계를 맞춘 비교에는 36개 모두에 60각초 기준을 적용한다. 달 위상·궁 진입·정지점 시각, 다른 천체, 상승점·하우스는 각각 별도 기준으로 검증한다.
