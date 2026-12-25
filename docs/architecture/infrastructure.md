# 인프라 구성

> Status: APPROVED
> Owner: Infra
> Last reviewed: 2026-12-25
> Canonical source: GitHub
> Origin: [Notion 인프라 구성 설계](https://app.notion.com/p/3c0eeed6b62d81269f60e1c69fbf9fcc)
> Approved by: Issue #87 요청자의 2026-08-27 배포 결정
> Updated by: [Issue #182](https://github.com/GuardBench/guardbench-backend/issues/182), [guardbench-iac PR #39](https://github.com/GuardBench/guardbench-iac/pull/39), [Issue #66](https://github.com/haeinChoe/guardbench-backend/issues/66), [Issue #70](https://github.com/haeinChoe/guardbench-backend/issues/70)

이 문서는 GuardBench Backend가 AWS 인프라에 기대는 계약이다. 실제 자원과 배포 설정은 `guardbench-iac`가 관리한다([ADR 0004](https://github.com/haeinChoe/guardbench-iac/blob/dev/docs/decisions/0004-backend-deploy.md)). 이 문서는 Backend가 의존하는 사실만 적고 자원 값은 iac 파일을 가리킨다. 공개 API·Domain·DB schema와 [ADR 0005](../decisions/0005-async-test-run-execution-contract.md)·[ADR 0008](../decisions/0008-async-testrun-persistence-contract.md)의 메시지·claim·Outbox 의미는 이 문서가 바꾸지 않는다.

이 문서의 값은 dev 환경 기준이며 Backend `dev` `e7fa356`과 iac `dev` `7410bc4`를 확인해 적었다. iac 파일 링크(ADR 0004 제외)는 모두 commit `7410bc4dead743616fe125cc243abdbd32bb4ccc`에 고정했다.

## iac 참조 파일

| 주제 | iac 파일 |
| --- | --- |
| VPC, subnet, NAT Gateway | [`terraform/shared/vpc.tf`](https://github.com/haeinChoe/guardbench-iac/blob/7410bc4dead743616fe125cc243abdbd32bb4ccc/terraform/shared/vpc.tf) |
| VPC Endpoint | [`terraform/shared/vpc-endpoints.tf`](https://github.com/haeinChoe/guardbench-iac/blob/7410bc4dead743616fe125cc243abdbd32bb4ccc/terraform/shared/vpc-endpoints.tf) |
| ECR | [`terraform/shared/ecr.tf`](https://github.com/haeinChoe/guardbench-iac/blob/7410bc4dead743616fe125cc243abdbd32bb4ccc/terraform/shared/ecr.tf) |
| ECS Cluster | [`terraform/shared/ecs.tf`](https://github.com/haeinChoe/guardbench-iac/blob/7410bc4dead743616fe125cc243abdbd32bb4ccc/terraform/shared/ecs.tf) |
| ECS Service, Task Role, Log Group | [`terraform/dev/ecs.tf`](https://github.com/haeinChoe/guardbench-iac/blob/7410bc4dead743616fe125cc243abdbd32bb4ccc/terraform/dev/ecs.tf) |
| ALB, Target Group | [`terraform/dev/alb.tf`](https://github.com/haeinChoe/guardbench-iac/blob/7410bc4dead743616fe125cc243abdbd32bb4ccc/terraform/dev/alb.tf) |
| Security Group | [`terraform/dev/security-groups.tf`](https://github.com/haeinChoe/guardbench-iac/blob/7410bc4dead743616fe125cc243abdbd32bb4ccc/terraform/dev/security-groups.tf) |
| SQS | [`terraform/dev/sqs.tf`](https://github.com/haeinChoe/guardbench-iac/blob/7410bc4dead743616fe125cc243abdbd32bb4ccc/terraform/dev/sqs.tf) |
| RDS | [`terraform/dev/rds.tf`](https://github.com/haeinChoe/guardbench-iac/blob/7410bc4dead743616fe125cc243abdbd32bb4ccc/terraform/dev/rds.tf) |
| Worker 자동 확장 | [`terraform/dev/dev-worker-autoscaling.tf`](https://github.com/haeinChoe/guardbench-iac/blob/7410bc4dead743616fe125cc243abdbd32bb4ccc/terraform/dev/dev-worker-autoscaling.tf) |
| 배포가 읽는 SSM Parameter | [`terraform/dev/backend-deploy.tf`](https://github.com/haeinChoe/guardbench-iac/blob/7410bc4dead743616fe125cc243abdbd32bb4ccc/terraform/dev/backend-deploy.tf) |
| SNS, alarm | [`terraform/dev/observability.tf`](https://github.com/haeinChoe/guardbench-iac/blob/7410bc4dead743616fe125cc243abdbd32bb4ccc/terraform/dev/observability.tf) |
| SageMaker classifier | [`terraform/dev/sagemaker-classifier.tf`](https://github.com/haeinChoe/guardbench-iac/blob/7410bc4dead743616fe125cc243abdbd32bb4ccc/terraform/dev/sagemaker-classifier.tf) |
| S3, CloudFront | [`terraform/frontend-dev/cloudfront-s3.tf`](https://github.com/haeinChoe/guardbench-iac/blob/7410bc4dead743616fe125cc243abdbd32bb4ccc/terraform/frontend-dev/cloudfront-s3.tf) |
| Task 환경변수 맵 | [`deploy/backend/environment.json`](https://github.com/haeinChoe/guardbench-iac/blob/7410bc4dead743616fe125cc243abdbd32bb4ccc/deploy/backend/environment.json) |
| API·Worker CPU, memory, Worker 동시성 | [`deploy/backend/dev.json`](https://github.com/haeinChoe/guardbench-iac/blob/7410bc4dead743616fe125cc243abdbd32bb4ccc/deploy/backend/dev.json) |
| Task Definition 조립과 Worker 컨테이너 헬스체크 | [`scripts/backend-deploy/task-definitions.ts`](https://github.com/haeinChoe/guardbench-iac/blob/7410bc4dead743616fe125cc243abdbd32bb4ccc/scripts/backend-deploy/task-definitions.ts) |
| 배포 절차 | [`docs/backend-deploy.md`](https://github.com/haeinChoe/guardbench-iac/blob/7410bc4dead743616fe125cc243abdbd32bb4ccc/docs/backend-deploy.md) |

## 전체 topology

```text
Browser
  │ HTTPS
  ▼
CloudFront Distribution
  ├─ /*       → private S3 bucket (OAC)
  └─ /api/*   → HTTP :80
                  ▼
             public ALB
                  │ HTTP :8080, ALB SG만 허용
                  ▼
             ECS Fargate Service: guardbench-dev-app (API, WORKER_ENABLED=false)
             ├─ Spring MVC HTTP API
             └─ Outbox Publisher

             ECS Fargate Service: guardbench-dev-worker (WORKER_ENABLED=true, 인바운드 없음)
             ├─ Outbox Publisher
             ├─ gb-run-resolve consumer
             ├─ gb-workitems consumer
             ├─ gb-run-finalize consumer
             ├─ HTTP Application Target 호출 ─ HTTPS :443 → NAT Gateway → 고객 AI Application
             └─ SageMaker Runtime `InvokeEndpoint` → Response Behavior Classifier

API와 Worker 공통
  ├─ PostgreSQL :5432 → private RDS
  └─ HTTPS :443 → VPC Endpoints
       ├─ SQS
       ├─ SageMaker Runtime
       ├─ ECR API / ECR DKR / S3 Gateway
       ├─ CloudWatch Logs
       └─ Secrets Manager
```

API와 Worker는 같은 이미지로 실행하며 `WORKER_ENABLED` 값만 다르다. 두 Service는 같은 공유 ECS Cluster의 private subnet에서 실행하고 public IP를 할당하지 않는다.

## 네트워크와 CloudFront

### VPC와 subnet

- 공유 VPC는 public subnet과 private subnet을 2개 AZ에 둔다([`vpc.tf`](https://github.com/haeinChoe/guardbench-iac/blob/7410bc4dead743616fe125cc243abdbd32bb4ccc/terraform/shared/vpc.tf)).
- public subnet은 Internet Gateway default route를 가지며 ALB와 NAT Gateway를 둔다.
- ECS Task, RDS와 Interface Endpoint는 private subnet에 둔다. RDS는 `publicly_accessible=false`이고 ECS Task에는 public IP를 할당하지 않는다.
- private subnet의 default route는 NAT Gateway 하나를 향한다. NAT Gateway는 첫 번째 public subnet에 있는 단일 NAT Gateway다.
- S3 Gateway Endpoint는 private route table에 연결되어 있다.

### 외부 호출 경로

Worker는 고객 AI Application(HTTP Application Target)을 호출한다. AWS 서비스 VPC Endpoint로는 갈 수 없는 이 호출은 private subnet의 NAT Gateway를 거쳐 나간다. Worker Security Group은 인터넷 방향으로 TCP 443 outbound만 허용하므로, dev에서 도달할 수 있는 Application Target은 443 포트를 쓰는 endpoint다. Backend의 URL 검증은 `http`와 `https` scheme을 모두 받아들이므로 이 제한은 Backend가 아니라 Security Group이 만든다.

### VPC Endpoint

AWS API 호출은 가능한 한 VPC Endpoint로 보낸다. Backend가 쓰는 Endpoint는 SQS, SageMaker Runtime, ECR API/DKR, S3 Gateway, CloudWatch Logs, Secrets Manager다. ECS Exec용 `ssmmessages` Endpoint도 있다. 전체 목록과 Private DNS 설정은 [`vpc-endpoints.tf`](https://github.com/haeinChoe/guardbench-iac/blob/7410bc4dead743616fe125cc243abdbd32bb4ccc/terraform/shared/vpc-endpoints.tf)에서 확인한다.

### CloudFront와 ALB 연결

- 기본 behavior(`/*`)는 private S3 bucket을 OAC로 읽는다. 확장자가 없는 경로는 CloudFront Function이 `index.html`로 바꾸며 `/api/`로 시작하는 경로는 바꾸지 않는다.
- `/api/*` behavior는 모든 HTTP method를 받고 cache policy `Managed-CachingDisabled`, origin request policy `Managed-AllViewerExceptHostHeader`를 쓴다. query string, cookie, `Content-Type`, `Authorization`, `Idempotency-Key`가 Backend로 전달된다.
- `/api/*` origin은 ALB DNS이며 `origin_protocol_policy=http-only`, port `80`이다. 이 behavior와 origin은 `api_origin_domain`을 지정할 때만 만들어진다.
- ALB에는 HTTP `80` listener만 있다. CloudFront-to-ALB 구간은 HTTP이고 Browser와 CloudFront 사이만 HTTPS다.
- Backend에는 CORS 설정이 없으므로 Browser는 CloudFront와 같은 origin의 `/api/*`로 API를 호출해야 한다.
- Frontend는 정적 SPA이며 실행 설정의 data mode가 `api`이면 Backend API를 호출한다. API 오류를 demo/mock 성공 응답으로 바꾸지 않는다.

### Security Group

| Security Group | 대상 | Inbound | Outbound |
| --- | --- | --- | --- |
| `guardbench-dev-alb-sg` | ALB | CloudFront origin-facing managed prefix list의 TCP 80 | API SG의 TCP 8080 |
| `guardbench-dev-api-sg` | API Service | ALB SG의 TCP 8080 | RDS SG의 TCP 5432, VPC Endpoint SG의 TCP 443, S3 managed prefix list의 TCP 443, `0.0.0.0/0`의 TCP 443 |
| `guardbench-dev-worker-sg` | Worker Service | 없음 | RDS SG의 TCP 5432, `0.0.0.0/0`의 TCP 443 |
| `guardbench-dev-rds-sg` | RDS | API SG, Worker SG와 개발자용 DB access host SG의 TCP 5432 | 없음 |
| `guardbench-dev-vpce-sg`(shared) | Interface Endpoint | dev에서는 API SG, Worker SG와 DB access host SG의 TCP 443을 추가한다 | 없음 |

규칙의 원본은 [`security-groups.tf`](https://github.com/haeinChoe/guardbench-iac/blob/7410bc4dead743616fe125cc243abdbd32bb4ccc/terraform/dev/security-groups.tf)다.

## API와 Worker 역할 분리

| 구분 | API | Worker |
| --- | --- | --- |
| ECS Service | `guardbench-dev-app` | `guardbench-dev-worker` |
| `WORKER_ENABLED` | `false` | `true` |
| ALB Target Group | 연결됨 (`guardbench-dev-api-tg`) | 연결 없음 |
| HTTP 서버 | `/health` | `/health`, `/health/worker` |
| Task 수 | `deploy/backend/dev.json`의 `api.desiredCount` (현재 1) | Application Auto Scaling이 조절 |
| Task 크기 | `dev.json`의 `api.cpu`, `api.memory` (현재 512, 1024) | `dev.json`의 `worker.cpu`, `worker.memory` (현재 512, 1024) |

Task는 Linux `X86_64` Fargate이며 이미지는 두 Service가 같다. 두 Service 모두 `minimumHealthyPercent=100`, `maximumPercent=200`과 deployment circuit breaker rollback을 쓰고 ECS Exec이 켜져 있다.

### 역할별 Bean

`guardbench.worker.enabled=true`일 때만 등록되는 Bean은 다음과 같다.

- Queue별 SQS polling adapter 3개와 `SqsPollingScheduler`, WorkItems 동시성 제어(`WorkItemConcurrencyController`), Worker 준비 상태 기록(`WorkerQueueReadiness`)
- `ResolveTestRunService`, `ExecuteTestRunService`와 최종 평가(Finalization) Worker 구성
- HTTP Application Target Adapter와 SageMaker classifier Adapter
- `GET /health/worker`

Outbox Publisher와 `SqsClient`는 `guardbench.sqs.enabled=true`(`SQS_ENABLED`)일 때 등록된다. 두 역할 모두 `SQS_ENABLED=true`이므로 API와 Worker가 모두 Outbox Publisher를 실행한다. 여러 Task가 같은 PENDING row를 발행하지 않도록 발행은 `FOR UPDATE SKIP LOCKED`로 row를 가져온다.

### Worker 자동 확장

Worker Service는 Application Auto Scaling `ecs:service:DesiredCount` 대상이며 [`dev-worker-autoscaling.tf`](https://github.com/haeinChoe/guardbench-iac/blob/7410bc4dead743616fe125cc243abdbd32bb4ccc/terraform/dev/dev-worker-autoscaling.tf)가 정의한다.

| 항목 | 값 |
| --- | --- |
| 최대 Task 수 | 변수 `dev_worker_max_capacity`, 기본 4 (허용 범위 1~4) |
| 최소 Task 수 | 배포가 SSM `worker-min-capacity`(변수 `dev_worker_min_capacity`, 기본 2)로 설정. Terraform은 0으로 등록하고 이후 값을 바꾸지 않는다 |
| 확장 지표 | `gb-workitems` Queue의 `ApproximateNumberOfMessagesVisible` ≥ 64 또는 `ApproximateAgeOfOldestMessage` ≥ 20초, 1분 1회. Task 1개 증가, cooldown 60초 |
| 축소 조건 | 같은 Queue에서 보이는 메시지 ≤ 8이고 가장 오래된 메시지 나이 ≤ 0이 1분 단위로 10회 연속. Task 1개 감소, cooldown 600초 |

첫 배포 전에는 Service의 desired count가 0이고 이미지가 없으므로, Terraform은 최소 개수를 0으로 등록해 Task가 먼저 뜨지 않게 한다. 배포 workflow가 Worker를 배포한 직후 최소 개수를 `worker-min-capacity`로 맞춘다([`docs/backend-deploy.md`](https://github.com/haeinChoe/guardbench-iac/blob/7410bc4dead743616fe125cc243abdbd32bb4ccc/docs/backend-deploy.md)).

Worker가 여러 Task로 늘어나도 Backend 계약은 같다. 같은 메시지는 DB claim으로 한 Task만 실행하고, Outbox Publisher는 여러 Task에서 함께 실행해도 안전하다. Resolve/Finalize consumer는 Task마다 한 번에 최대 10개를 받아 순차 처리한다.

## 헬스체크

### API: `/health`

ALB Target Group은 `GET /health`를 사용한다. matcher `200`, interval `30초`, timeout `5초`, healthy/unhealthy threshold `2`이며 port는 traffic port(8080)다. `/health`는 HTTP 서버가 응답하는지만 확인하고 DB나 SQS 같은 외부 의존성은 확인하지 않는다. API Service는 시작 후 `120초` 동안 ALB 헬스체크 실패를 무시하고(health check grace period), Target Group의 deregistration delay는 `30초`다.

### Worker 헬스체크

`GET /health/worker`는 Worker가 시작한 뒤 세 Queue(resolve, work-items, finalize)를 각각 한 번 이상 성공적으로 읽었는지 알려 준다. 모두 읽었으면 `200`, 아니면 `503`이다. 본문은 `/health`처럼 비어 있다.

- `ReceiveMessage` 호출이 성공하면 읽은 것으로 본다. 메시지가 없는 빈 응답도 성공이다. 호출이 예외로 끝나면 기록하지 않는다.
- 메시지 처리 결과와는 관계없다. 시험 메시지나 TestRun을 만들지 않는다.
- 한 번 `200`이 되면 다시 `503`이 되지 않는다. SQS 장애 때 Worker가 계속 재시작되는 것을 막기 위해서다.
- `WORKER_ENABLED=true`일 때만 이 주소가 있다. API만 켜면 `404`이다. `/health`는 바뀌지 않는다.
- ECS rolling 배포는 새 Worker가 이 검사를 통과해야 이전 Worker를 내린다. Task Definition의 헬스체크 설정은 `guardbench-iac`에서 한다.

이미지에는 Paketo health checker가 들어 있다. 이미지에 셸이 없으므로 exec 형식(`CMD`)으로 실행한다. 대상 주소는 환경변수로 정하며, 같은 이미지를 API와 Worker가 함께 쓰므로 이미지에는 넣지 않고 Task Definition의 container environment에 둔다.

| 값 | 설명 |
| --- | --- |
| 명령 | `["CMD", "/workspace/health-check"]` |
| `THC_PATH` | Worker는 `/health/worker` |
| `THC_PORT` | container port 값(현재 `8080`) |
| interval / timeout / retries / startPeriod | 10초 / 5초 / 3회 / 180초 |

성공하면 종료 코드 `0`, 실패하면 `0`이 아닌 값이다. 대상은 항상 컨테이너 안의 localhost이다. 위 컨테이너 헬스체크는 Worker Task Definition에만 들어가며 API는 ALB Target Group으로 판정한다. Gradle `bootBuildImage`의 `java-tiny` builder에는 health checker buildpack이 없어 `build.gradle`에서 따로 추가한다.

## 이미지와 배포 경계

Backend 저장소에는 Dockerfile이 없다. Spring Boot Gradle plugin의 `bootBuildImage`로 Java 21 OCI image를 만든다. 이미지 빌드와 ECR push, Task Definition 등록, ECS 배포는 `guardbench-iac`의 workflow가 수행한다([`docs/backend-deploy.md`](https://github.com/haeinChoe/guardbench-iac/blob/7410bc4dead743616fe125cc243abdbd32bb4ccc/docs/backend-deploy.md)).

- ECR repository는 tag를 immutable로 두고, Task Definition은 `latest`가 아니라 Backend commit SHA tag를 쓴다.
- `bootBuildImage`는 builder/buildpack을 항상 pull(`pullPolicy=ALWAYS`)해 최신 patch JRE를 받고, CVE-2026-114938 완화를 위해 runtime `JAVA_TOOL_OPTIONS`에 `-XX:-UseBASE64Intrinsics`를 추가한다.
- Task Definition은 배포할 때마다 `environment.json`, `dev.json`, SSM Parameter와 입력 SHA로 새로 조립한다. Terraform은 Service와 bootstrap Task Definition만 만들고 이후 Task Definition revision과 desired count는 배포 workflow가 소유한다.
- 배포 순서는 Worker, API 순이며 API와 Worker는 항상 같은 SHA로 배포한다([ADR 0004](https://github.com/haeinChoe/guardbench-iac/blob/dev/docs/decisions/0004-backend-deploy.md)).
- 로그는 Log Group `/ecs/guardbench-dev/app`에 14일 보존하며 stream prefix는 API `app`, Worker `worker`다.

### Backend CI 검증과 배포 경계

Backend CI는 `dev`와 `main` 대상 PR·push에서 필요한 검증을 수행한다. `workflow_dispatch`는 수동 CI
검증 전용이며, deployment input이나 AWS/OIDC 접근 권한을 제공하지 않는다. 현재 workflow에는 ECS/ECR
배포 job과 worker image sync 경로가 없다.

배포는 `guardbench-iac`가 맡고([ADR 0004](https://github.com/haeinChoe/guardbench-iac/blob/dev/docs/decisions/0004-backend-deploy.md)), Backend CI는 `dev` push에서 이미지 관련 파일이 바뀌고 `verify`를 통과하면 commit SHA를 `deploy-backend.yml`에 알리기만 한다. Backend 저장소에는 AWS 권한이 없으며, 호출 여부는 저장소 변수 `IAC_DEPLOY_ENABLED`로 켜고 끈다. PR, `main` push, 수동 실행에서는 호출하지 않는다.

`dev`와 `main`은 integration/stable Git branch다. 두 branch ruleset 모두 PR과 status context `verify`를
요구한다. main ruleset은 기존 PR 보호, branch deletion 및 non-fast-forward 방지 규칙을 유지한다.

이 문서의 AWS topology, resource, OIDC 및 Task Definition 값은 인프라 설계를 기록한 것이며, 실제 자원과 배포 설정은 `guardbench-iac`에서 관리한다. Backend CI가 직접 배포를 실행하거나 AWS 리소스에 접근하지는 않는다. 향후 `main → staging` 배포는 별도 Issue에서 정의한다.

## Task 환경변수

환경변수 이름과 값의 출처는 [`environment.json`](https://github.com/haeinChoe/guardbench-iac/blob/7410bc4dead743616fe125cc243abdbd32bb4ccc/deploy/backend/environment.json) 한 파일에 있고, 값이 비어 있으면 배포가 Task Definition을 만들지 않고 멈춘다. 값은 Terraform이 기록한 SSM Parameter(`/guardbench/dev/backend/environment/*`)나 `dev.json`에서 온다.

| 이름 | 역할 | 값 또는 주입원 | 이유 |
| --- | --- | --- | --- |
| `SERVER_PORT` | 공통 | SSM `container_port` (`8080`) | ALB Target Group과 일치 |
| `SPRING_DOCKER_COMPOSE_ENABLED` | 공통 | `false` | ECS에서 로컬 compose lifecycle 비활성화 |
| `SPRING_DATASOURCE_URL` | 공통 | SSM `datasource_url` (RDS JDBC URL) | PostgreSQL 연결 |
| `SPRING_DATASOURCE_USERNAME` | 공통 | RDS managed secret의 `username` | ECS secret JSON key 주입 |
| `SPRING_DATASOURCE_PASSWORD` | 공통 | RDS managed secret의 `password` | ECS secret JSON key 주입 |
| `AWS_REGION` | 공통 | SSM `aws_region` | SQS·SageMaker Runtime client Region |
| `SQS_ENABLED` | 공통 | `true` | SQS client와 Outbox Publisher 활성화 |
| `WORKER_ENABLED` | 역할별 | API `false`, Worker `true` | Worker 전용 Bean 선택. 배포가 값을 검사하며 설정 파일로 바꿀 수 없다 |
| `SAGEMAKER_CLASSIFIER_ENDPOINT_NAME` | 공통 | SSM `classifier_endpoint_name` (`guardbench-qwen3-4b-endpoint`) | Real-Time endpoint 이름 |
| `GUARDBENCH_WORKER_WORK_ITEMS_CONCURRENCY` | Worker | `dev.json`의 `worker.workItemsConcurrency` (현재 `8`) | Task 내부 WorkItems 동시 실행 상한. 양의 정수이며 Resolve/Finalize에는 적용하지 않음 |
| `GUARDBENCH_SQS_QUEUE_URLS_RESOLVE` | 공통 | SSM `queue_url_resolve` | startup의 `GetQueueUrl` 호출 제거 |
| `GUARDBENCH_SQS_QUEUE_URLS_WORK_ITEMS` | 공통 | SSM `queue_url_work_items` | startup의 `GetQueueUrl` 호출 제거 |
| `GUARDBENCH_SQS_QUEUE_URLS_RUN_FINALIZE` | 공통 | SSM `queue_url_run_finalize` | startup의 `GetQueueUrl` 호출 제거 |

Worker Task Definition에는 위 표 외에 `THC_PATH`, `THC_PORT`가 들어간다. scheduling 스레드 수는 환경변수로 넣지 않고 `application.yml`의 `spring.task.scheduling.pool.size`(현재 `5`, `@Scheduled` 메서드 수와 같음)를 쓴다. `GUARDBENCH_WORKER_WORK_ITEMS_SHUTDOWN_TIMEOUT_SECONDS`는 주입하지 않으므로 `application.yml` 기본값 `30`(초)을 쓴다.

Classifier system prompt는 Task 환경변수로 주입하지 않고 저장소 파일(`src/main/resources/prompts/classifier/v2-format-strict.txt`)에서 읽으며, user message 형식은 코드에 고정한다.

Queue URL 세 개는 secret이 아니며 Task Definition 환경변수로 직접 넣는다. 명시적 URL을 모두 주입하므로 application Task Role에 `sqs:GetQueueUrl`은 필요하지 않다.

## SQS와 runtime 동작

| Source Queue | Payload | DLQ |
| --- | --- | --- |
| `guardbench-dev-gb-run-resolve` | `TestRunRequested` | 같은 이름 + `-dlq` |
| `guardbench-dev-gb-workitems` | `TestExecutionRequested` | 같은 이름 + `-dlq` |
| `guardbench-dev-gb-run-finalize` | `TestExecutionCompleted` | 같은 이름 + `-dlq` |

세 Source Queue는 Standard이며 visibility timeout `90초`, receive wait time `20초`이고 retention은 지정하지 않아 SQS 기본값(4일)을 쓴다. 각 Source Queue의 redrive policy는 자기 DLQ를 가리키며 `maxReceiveCount=5`다. 각 DLQ의 retention은 `14일`이다. 원본은 [`sqs.tf`](https://github.com/haeinChoe/guardbench-iac/blob/7410bc4dead743616fe125cc243abdbd32bb4ccc/terraform/dev/sqs.tf)다.

### 시간 값의 관계

Backend의 SQS visibility timeout(`guardbench.sqs.polling.visibility-timeout-seconds`, `90`)과 claim lease(`guardbench.claim.lease-seconds`, 기본 `45`)는 `application.yml`·`ClaimProperties`와 iac `sqs.tf`가 같은 값을 따로 가진다. `sqs.tf`는 claim lease 45초와 처리 buffer 15초를 두고 visibility timeout이 이 합보다 큰지 Terraform `check`로 검증한다. Backend에서 claim lease나 visibility timeout을 바꾸면 `sqs.tf`의 값과 `check`를 함께 바꾸어야 한다. `ReceiveMessage`는 요청마다 `guardbench.sqs.polling.visibility-timeout-seconds`를 지정하므로 이 값이 Queue 기본값보다 우선한다.

### Consumer

현재 Resolve/Finalize consumer는 한 번에 최대 10개를 받고 순차 처리하며, WorkItems consumer는 `GUARDBENCH_WORKER_WORK_ITEMS_CONCURRENCY`로 bounded executor의 최대 in-flight 수를 제한한다. WorkItems는 가용 slot만큼만 `ReceiveMessage`를 요청하고, 실제 수신한 메시지의 처리·ACK가 끝나거나 실패한 뒤 slot을 반환한다. 따라서 설정값이 2/4여도 scheduler pool 확장만으로 동시성을 만들지 않으며, WorkItems 외 queue의 처리 계약은 변하지 않는다. 수신 시점부터 실제 처리 시작까지의 대기는 `workerDispatchWaitMs`로 기록하고, `queueWaitMs`는 기존 SQS 전송 시각부터 배치 수신 시각까지의 의미를 유지한다.

종료 시 WorkItems 신규 수신과 제출을 중단하고 `GUARDBENCH_WORKER_WORK_ITEMS_SHUTDOWN_TIMEOUT_SECONDS`만큼 in-flight 작업을 기다린다. 제한 시간 안에 끝난 작업만 기존 ACK 규칙을 적용하며, 미완료 작업은 조기 ACK하지 않아 SQS visibility 만료 후 재전달될 수 있다.

배포 후에는 startup 로그의 `WorkItems worker 동시성 설정을 적용합니다`에서 `concurrency`와 `shutdownTimeoutSeconds`를 확인한다. 이후 WorkItem 처리 시작 로그의 `configuredConcurrency`, `currentInFlight`, `workerDispatchWaitMs`를 Logs Insights에서 `testRunId`·`snapshotId`와 함께 조회해 설정 상한 초과가 없는지, 수신 후 대기가 별도 기록되는지 확인한다.

consumer는 결과 DB commit 뒤 `DeleteMessage`한다. nack에는 `ChangeMessageVisibility`를 호출하지 않으므로 재처리는 visibility timeout 90초가 끝난 뒤 재전달로 일어난다. 이 값은 15초 Provider timeout보다 길고 claim lease 45초와 처리 buffer를 포함해 정했다. malformed 메시지는 삭제하지 않아 `maxReceiveCount` 소진 뒤 DLQ로 이동한다.

### Outbox Publisher

Outbox Publisher는 API와 Worker Task 안에서 1초 fixed delay, batch 10으로 `SendMessageBatch`를 호출한다. 실패 항목은 `PENDING`에 남아 다음 1초 주기에 다시 시도되며 현재 구현에는 지수 backoff가 없다. `PUBLISHED` 자동 정리도 하지 않는다.

## RDS PostgreSQL

설정 원본은 [`rds.tf`](https://github.com/haeinChoe/guardbench-iac/blob/7410bc4dead743616fe125cc243abdbd32bb4ccc/terraform/dev/rds.tf)이며 Backend가 의존하는 값은 다음과 같다.

| 설정 | dev 값 |
| --- | --- |
| Engine | PostgreSQL `16.14`, auto minor upgrade 켬 |
| Instance | Single-AZ, 변수 `dev_db_instance_class` 기본 `db.t4g.micro` |
| Storage | encrypted gp3, 변수 기본 20 GiB, autoscaling 최대 100 GiB |
| Database / user | `guardbench` / `guardbench` |
| Backup retention | 변수 기본 1일 |
| Deletion protection | 끔, 삭제 시 final snapshot 없음 |

- DB subnet group은 private subnet으로 구성하고 TCP 5432는 API, Worker와 개발자용 DB access host Security Group에서만 허용한다.
- `manage_master_user_password=true`로 RDS가 password를 생성·회전 가능한 Secrets Manager secret으로 관리한다. password는 tfvars, Terraform output, GitHub secret이나 Task Definition 평문에 넣지 않고 ECS secret 참조로만 주입한다.
- Flyway는 API와 Worker가 시작할 때 `src/main/resources/db/migration`의 migration을 적용한다. 별도 migration container는 없다. 적용된 migration 파일은 수정하지 않고 새 버전을 추가하며, 배포할 SHA의 migration 버전이 실행 중인 버전보다 낮으면 배포가 멈춘다([ADR 0004](https://github.com/haeinChoe/guardbench-iac/blob/dev/docs/decisions/0004-backend-deploy.md)).
- JDBC URL은 `jdbc:postgresql://{rds-address}:5432/guardbench?sslmode=require`다.
- `application.yml`은 Hikari pool을 설정하지 않아 기본값을 쓴다. Worker가 늘어나면 Task마다 pool이 생기므로 Task 수를 늘리기 전에 pool 상한과 RDS connection 한도를 함께 결정한다.

## IAM

### Task execution role

API와 Worker가 같은 role(`guardbench-dev-ecs-exec-role`)을 쓴다.

- ECR image pull과 CloudWatch Logs 전송에 `AmazonECSTaskExecutionRolePolicy`를 사용한다.
- RDS managed secret 하나에만 `secretsmanager:GetSecretValue`를 허용한다.

### Application task role

API와 Worker는 각자 Task Role을 쓴다. API는 `guardbench-dev-api-task-role`, Worker는 `guardbench-dev-worker-task-role`이다. Application 호출 주체는 API key가 아니라 ECS task role의 IAM credentials다. 배포는 SSM target `api-task-role-arn`, `worker-task-role-arn`을 읽어 역할별 Task Definition에 넣는다.

| 권한 | 대상 | API role | Worker role |
| --- | --- | --- | --- |
| `sqs:SendMessage` | 세 Source Queue | 허용 | 허용 |
| `sqs:ReceiveMessage`, `sqs:DeleteMessage` | 세 Source Queue | 없음 | 허용 |
| `sagemaker:InvokeEndpoint` | classifier endpoint 하나(`arn:aws:sagemaker:ap-northeast-2:<account-id>:endpoint/guardbench-qwen3-4b-endpoint`) | 없음 | 허용 |
| `ssmmessages:CreateControlChannel`, `CreateDataChannel`, `OpenControlChannel`, `OpenDataChannel` | ECS Exec | 허용 | 허용 |

Outbox Publisher는 API와 Worker에서 모두 실행되고 발행할 행을 가리지 않으므로 두 role 모두 세 Source Queue에 보낼 수 있어야 한다. Queue polling과 classifier 호출은 `guardbench.worker.enabled=true`일 때만 등록되는 Bean이 하므로 Worker role에만 권한이 있다.

Queue URL을 직접 주입하므로 `sqs:GetQueueUrl`은 주지 않는다. DLQ에 애플리케이션이 직접 쓰거나 읽는 권한도 주지 않는다. AWS access key는 image, Task 환경변수와 GitHub 저장소에 두지 않는다.

## 관측성과 alarm

현재 애플리케이션은 JSON logging과 custom CloudWatch metric을 내보내지 않는다. awslogs의 text log, AWS native metric과 log metric filter만 사용한다. ECS Container Insights는 Cluster에 켜져 있다.

알림 alarm은 [`observability.tf`](https://github.com/haeinChoe/guardbench-iac/blob/7410bc4dead743616fe125cc243abdbd32bb4ccc/terraform/dev/observability.tf)에 있고 `guardbench-dev-ops` SNS Topic으로 보낸다. 이메일 subscription은 변수 `alarm_email`을 지정할 때만 만들어지며 수신자가 확인해야 한다.

| 대상 | Alarm |
| --- | --- |
| 각 DLQ | `ApproximateNumberOfMessagesVisible >= 1`, 1분 1회 |
| 각 Source Queue | `ApproximateAgeOfOldestMessage > 60초`, 1분 1회 |
| 앱 로그 | metric filter `?ERROR ?Exception`이 만드는 `AppErrorCount`(namespace `GuardBench/dev`) 합계 > 0, 5분 1회 |
| API Service CPU | `CPUUtilization` 평균 > 80%, 5분 3회 |

`dev-worker-autoscaling.tf`의 Queue 지표 alarm은 Worker 확장·축소 정책을 호출하며 SNS로 알리지 않는다. ALB, RDS, ECS `RunningTaskCount`, Worker CPU·memory에 대한 alarm은 현재 정의되어 있지 않다.

`OutboxOldestPendingAgeSeconds`, `OutboxPendingCount`, TestRun 체류 시간은 현재 코드가 metric을 내보내지 않아 CloudWatch alarm으로 만들 수 없다. 배포 직후와 장애 대응 시 아래 SQL을 수동으로 확인한다.

```sql
select count(*) as pending_count,
       extract(epoch from (current_timestamp - min(created_at))) as oldest_pending_seconds
from outbox_event
where status = 'PENDING';
```

이 query는 `outbox_event(status, created_at)` index(`idx_outbox_event_status_created_at`)와 일치한다. 입력, Application response, EvaluationResult, classifier prompt 전문, classifier provider 응답, secret과 SDK 예외의 credential 값은 로그에 남기지 않는다.

## SageMaker Response Behavior Classifier

classifier 요청·응답 형식과 `COMPLY`/`REFUSE` → `ALLOW`/`BLOCK` 변환은 [SageMaker Response Behavior Classifier Adapter](../integrations/sagemaker-classifier-adapter.md)가 소유한다. 인프라 쪽 계약은 다음과 같다.

- Worker만 classifier를 호출한다. API는 호출하지 않는다.
- Endpoint 이름 `guardbench-qwen3-4b-endpoint`는 iac가 정하고 `SAGEMAKER_CLASSIFIER_ENDPOINT_NAME`으로 주입한다.
- Real-Time endpoint는 `InService`인 동안 instance-hour 과금이 발생한다. 변수 `sagemaker_classifier_endpoint_enabled`는 기본 `false`이며, `false`는 endpoint만 만들지 않고 model, endpoint configuration, execution role, InvokeEndpoint policy와 PrivateLink는 유지한다.
- Endpoint가 없으면 classifier 호출은 실패하며 임의의 판정으로 대체하지 않는다.
- Provider 호출 한도는 `application.yml`의 `guardbench.sagemaker.*`(전체 15초, 시도당 5초, SDK 재시도 없음)다. Provider 재시도는 Worker claim retry 한 계층에만 둔다.

## 의도적으로 보류한 항목

- 약 5초 같은 조기 재전달(nack 시 `ChangeMessageVisibility`)과 stale TestRun reconciler
- Outbox 지수 backoff와 `PUBLISHED` 자동 정리
- custom domain, ACM을 이용한 CloudFront-to-ALB HTTPS
- prod stack 생성
- JSON structured logging과 application custom metric
- ALB, RDS, ECS Task 수에 대한 alarm
- Multi-AZ RDS, NAT Gateway 이중화와 multi-region DR

이 항목은 현재 dev 운영을 막지 않는다. 코드 변경이 필요한 항목을 Terraform만으로 구현한 것으로 간주하지 않는다.

## 참고 자료

- [Amazon ECS task definition parameters](https://docs.aws.amazon.com/AmazonECS/latest/developerguide/task_definition_parameters.html)
- [Amazon ECS task execution IAM role](https://docs.aws.amazon.com/AmazonECS/latest/developerguide/task_execution_IAM_role.html)
- [CloudFront managed origin request policies](https://docs.aws.amazon.com/AmazonCloudFront/latest/DeveloperGuide/using-managed-origin-request-policies.html)
- [CloudFront managed prefix list](https://docs.aws.amazon.com/AmazonCloudFront/latest/DeveloperGuide/LocationsOfEdgeServers.html#managed-prefix-list)
- [Amazon RDS managed master password](https://docs.aws.amazon.com/AmazonRDS/latest/UserGuide/rds-secrets-manager.html)
- [Amazon SQS visibility timeout](https://docs.aws.amazon.com/AWSSimpleQueueService/latest/SQSDeveloperGuide/sqs-visibility-timeout.html)
- [Amazon SQS dead-letter queues](https://docs.aws.amazon.com/AWSSimpleQueueService/latest/SQSDeveloperGuide/sqs-dead-letter-queues.html)
