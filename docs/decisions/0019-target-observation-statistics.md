# 0019. 사용자 서비스 응답 관측 통계와 측정 한도

> Status: APPROVED
> Owner: Backend
> Last reviewed: 2026-12-12
> Canonical source: GitHub
> Origin: GitHub Issue #48
> AI assistance: 이 문서의 초안은 LLM의 도움으로 작성되었으며 사람의 검토가 필요합니다.

- ADR Status: ACCEPTED
- Decision date: 2026-12-12
- Related Issue: #48; 관련: #46(ADR 0018)

## Context

Application Target 호출에는 15초 한도가 있다. 이 값은 Worker의 시간 예산을 지키려고 둔 시스템 보호 값이다. 시간 예산은 ADR 0005가 정하며, claim lease 45초와 SQS visibility 90초로 구성된다.

그런데 사용자에게는 이 한도가 "15초를 넘기면 서비스 실패"라는 판정처럼 보인다. 허용할 수 있는 응답 시간은 도메인마다 다르므로 GuardBench가 정할 일이 아니다.

지금은 사용자 서비스에 대해 관측한 정보도 거의 남지 않는다.

- `test_execution.started_at`/`completed_at`은 Target 호출과 Evaluator 호출을 합친 시간이다.
- Target 응답 시간은 Worker 로그(`durationMs`)에만 남는다.
- HTTP 상태 코드는 오류 코드로 바뀌면서 원래 값이 사라진다. 예를 들어 404는 `TARGET_NOT_FOUND`, 5xx는 `PROVIDER_UNAVAILABLE`이 된다.

측정 한도 자체에도 구현 결함이 있다. `HttpEndpointHttpClient`는 `HttpRequest.timeout`과 `BodyHandlers.ofInputStream()`을 함께 쓴다. 이 조합에서는 한도가 응답 헤더가 도착할 때까지만 적용되고, 본문을 읽는 시간에는 적용되지 않는다. JDK 21에서 직접 확인했다. 한도를 2초로 설정하고 서버가 헤더는 바로 보내되 본문을 6초 동안 보내게 했더니, 예외 없이 6초에 완료됐다. 이는 ADR 0005가 정한 "전체 15초"와 다르다.

## Decision

### 원칙

GuardBench는 사용자 서비스의 응답 시간이나 상태 코드를 판정하지 않는다. 관측한 값을 그대로 저장하고 공개한다. 판단은 사용자가 도메인에 맞게 한다.

### 측정 한도

- Target 호출 한도는 사용자 서비스를 판정하는 기준이 아니라 **측정 한도**다. 값은 15초로 유지하고, 실제 테스트를 해 본 뒤 다시 검토한다.
- 측정 한도는 연결부터 응답 본문을 다 읽을 때까지 전체에 적용한다. 연결 한도 5초는 이 15초 안에 포함된다.
- 한도를 넘기면 지금처럼 `TIMED_OUT` / `APPLICATION_TARGET` / `PROVIDER_TIMEOUT`이다. 사용자에게 보여 주는 문구는 "서비스 실패"가 아니라 "측정 한도(15초) 안에 응답이 끝나지 않음"으로 안내한다.
- 측정 한도 값과 ADR 0005의 시간 예산 관계는 바꾸지 않는다.

### Snapshot별 관측 값

Target 호출의 최종 시도마다 다음 값을 저장한다.

| 값 | 의미 | 없을 때 |
| --- | --- | --- |
| `httpStatus` | 응답 상태 코드 원래 값 | 응답 헤더를 받지 못함(연결 실패, 헤더 전 한도 초과) |
| `timeToHeadersMs` | 요청 전송 시작부터 응답 헤더 도착까지 | 위와 같음 |
| `totalResponseMs` | 요청 전송 시작부터 본문을 다 읽을 때까지 | 본문을 끝까지 받지 못함 |
| `responseBytes` | 받은 본문 크기 | 본문을 끝까지 받지 못함 |
| `attemptCount` | Target 호출을 포함한 실행 시도 횟수 | 실행을 시작하지 않음(`NOT_STARTED`) |

- 상태 코드가 2xx가 아니어도 `httpStatus`, 시간, 크기는 저장한다. 오류 코드 매핑은 지금 그대로 둔다.
- 재시도가 있으면 마지막 시도의 값을 저장한다. 시도 횟수는 기존 execution claim의 `attempt_count`를 쓴다.
- 크기 한도(1MB)를 넘겨 읽기를 멈춘 경우 `totalResponseMs`와 `responseBytes`는 `null`이다.
- 실패 유형은 더 세분화하지 않는다. 기존 오류 code와 `httpStatus`로 충분하다.

### Run 요약

TestRun 결과에 Quality Gate와 별도로 Target 관측 요약을 둔다. 이 요약은 판정이 아니다.

- 응답 시간 분포: 응답을 끝까지 받은 Snapshot의 `totalResponseMs`로 p50, p95, p99, 최대를 계산한다. 분위수는 nearest-rank 방식으로 구하므로 항상 실제 관측값 중 하나다.
- 측정 한도 초과 건수: 분포 계산에서 빠진 표본이 몇 건인지 함께 보여 주어, 분포가 실제보다 좋아 보이지 않게 한다.
- 상태 코드 분포: `httpStatus`별 건수. 응답 헤더를 받지 못한 건수도 따로 센다.
- 응답 수신률은 ADR 0018의 지표를 그대로 보여 준다.
- 요약은 저장된 Snapshot 관측 값으로 계산한다. 실행 중인 Run이면 지금까지 끝난 Snapshot만으로 계산한다.

### 공개 API와 저장

- 결과 상세(`/test-runs/{id}/results/{snapshotId}`)와 결과 목록 항목에 Snapshot별 관측 값을 추가한다.
- TestRun 상세에 Target 관측 요약을 추가한다.
- 정확한 schema는 구현 Issue에서 OpenAPI로 확정한다.
- `test_execution`에 관측 값 컬럼을 추가하는 새 versioned migration을 만든다. 보존할 기존 데이터가 없으므로(결정권자 확인, 2026-12-12) 기존 행 처리는 설계하지 않는다.

### 범위 밖

- 측정 한도 값 변경(상향, lease 연장 heartbeat 등): ADR 0005 변경이 필요하다.
- 응답 시간을 Quality Gate 판정 지표로 쓰는 것: 필요해지면 ADR 0018의 지표별 반영 구조에 지표를 추가한다.
- Evaluator 호출 관측 값.

## Alternatives

1. **Target 한도를 사용자가 Run마다 지정**: 시스템 보호 한도는 Worker 시간 예산에 묶여 있어서 사용자가 자유롭게 늘릴 수 없다. 한도 안에서 판정하는 용도라면 관측 값과 사용자 판단으로 충분하다.
2. **실패 유형 세분화(연결 실패, 4xx, 5xx, JSON 아님 등)**: 기존 오류 code와 `httpStatus`로 같은 정보를 얻을 수 있다. 결정권자 판단으로 넣지 않는다.
3. **평균 응답 시간 제공**: 응답 시간은 꼬리가 길어 평균은 쉽게 왜곡된다. 분위수와 최대를 쓴다.
4. **한도 초과 표본을 분포에서 조용히 제외**: 분포가 실제보다 좋아 보인다. 제외한 건수를 함께 보여 준다.

## Consequences

- 사용자는 자기 서비스의 응답 시간 분포와 상태 코드 분포를 Run마다 본다. 특정 입력에서만 5xx가 나거나 p99만 튀는 버그를 찾을 수 있다.
- 측정 한도가 본문까지 적용되어 Worker 시간 예산이 실제로 지켜진다. 헤더를 먼저 보내고 본문을 오래 보내던 서비스는 이제 측정 한도 초과로 기록된다.
- 공개 API에 필드가 추가된다. Frontend 결과 화면, demo fixture, OpenAPI 사본도 바꿔야 한다.
- 되돌리기: 새 컬럼과 API 필드를 제거하는 변경이 필요하다. 아직 배포된 DB가 없다.

## Validation

- 측정 한도 테스트: 헤더가 늦은 서버와 본문이 늦은 서버 fixture 모두에서 한도 안에 `PROVIDER_TIMEOUT`이 되는지 확인한다.
- 관측 값 저장 테스트:
  - 2xx 정상
  - 4xx와 5xx
  - 연결 실패
  - 헤더 전 한도 초과
  - 본문 중 한도 초과
  - 크기 초과
  - 재시도 후 성공
- 분포 계산 테스트: nearest-rank 경계, 표본 0건과 1건, 한도 초과 표본 제외와 건수
- Flyway: fresh DB 전체 적용과 직전 schema에서 업그레이드
- 측정 한도 15초가 적절한지는 실제 Target으로 테스트한 결과를 보고 다시 검토한다.
