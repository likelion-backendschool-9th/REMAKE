# 백엔드 성능 테스트 가이드

에이전트용 영문 문서: [`docs/agent/backend-performance-test.md`](../agent/backend-performance-test.md)

`backend/perf/` 아래에 구성한 재현 가능한 백엔드 성능 테스트 세트입니다. `#436`의 1차 기준(B1~B9)을 계승하면서, 운영과 동일한 컨테이너 제약(`mem_limit: 2g`, `cpus: 2.0`)을 건 로컬 Docker 환경에서 피크·스파이크·동시성·DB 커넥션 풀을 검증합니다.

## 필수 안전 수칙

1. **공용 운영 서버(`remake.newlecture.com`)에서는 고부하·스파이크·동시성·DB풀·이벤트 폭주·대용량 업로드 테스트를 절대 실행하지 않습니다.** 다른 팀과 물리 CPU·디스크 I/O·호스트 Nginx를 공유하기 때문입니다.
2. 모든 스크립트는 로컬 성능 테스트 환경에서만 실행합니다. 공용 운영 서버 스모크 모드(`-Mode prod` / `-Target prod`)는 테스트 계정 로그인(T1)으로 토큰을 받았는데, `#717`에서 T1과 함께 지웠습니다. `run-k6.ps1`은 `-Target local`만 받고 로컬 호스트 외 대상을 코드로 막습니다.
3. **운영 서버의 실제 AI/OCR 및 결제 API는 부하 테스트에서 제외합니다.** AI/OCR 시나리오는 로컬의 경량 Mock Gemini 서버(`perf-mock-gemini`)로만 측정하고, 운영 AI/OCR 응답 시간은 `#378` U5 실측 SQL로 비교합니다.
4. `backend/perf/results/`와 `backend/perf/.tokens*.json`은 커밋하지 않습니다(`.gitignore`에 등록됨).

## 성능 목표 기준 (제안, #436)

> 확정 전 제안 기준입니다. 기획 정의서에 명시된 기준은 식단표 생성 30초 목표뿐이며, 나머지 수치는 `#192` 제안 시 1차 측정 결과와 맞춰 최종 확정합니다.

| 구분 | 지표 | 평상시 (VU 10) | 피크 (VU 30~50) | 스파이크 (VU 100~150, 로컬 2GB) |
| --- | --- | --- | --- | --- |
| 조회 API | `p95` | 300ms 이하 | 500ms 이하 | 1,500ms 이하 (종료 후 30초 내 회복) |
| 쓰기 API | `p95` | 500ms 이하 | 1,000ms 이하 | 2,000ms 이하, 정합성 오류 0건 |
| 안정성 | `5xx` / 실패율 | 0% | 0.5% 미만 | 1% 미만, OOM·컨테이너 다운 0건 |
| 이벤트 저장 | 유실률 | 초당 100건 × 60초 → 유실 0건 | — | — |
| DB / 쿼리 | HikariCP / 인덱스 / N+1 | 타임아웃 0건, 인덱스 사용, N+1 0건 | 동일 | 한계 VU 기록 |
| 메모리 | 2GB 컨테이너 (`MaxRAMPercentage=75`) | 힙 70% 미만 | 힙 85% 미만 | OOM 0건 (9.6MB 동시 30건 업로드 포함) |

## `backend/perf/` 파일 구성

- `docker-compose.perf.yml`: 개발용 DB(`5432`)와 완전히 격리된 성능 전용 PostgreSQL(`15432`), 경량 Mock Gemini 서버(`perf-mock-gemini:9090`), 운영 스펙 백엔드(`18080`, `mem_limit: 2g`, `cpus: 2.0`).
- `mock-gemini/server.js`: 외부 Gemini 비용·한도 없이 OCR(`OcrReceiptItemParser` 헤더 형식 준수)·AI 레시피·식단표 요청에 지연 응답을 반환하는 Node 경량 목 서버.
- `sql/seed_perf.sql`: 150명의 테스트 계정(`perf-user-001`~`perf-user-150`), 냉장고 재료, 영수증, 레시피, 식단표, 장바구니, 알림, 공유 레시피 50개와 이번 주 저장 기록을 생성하는 멱등 시드 SQL. DB 이름이 `remake_perf`가 아니거나 비성능 계정이 30명 이상이면 실행을 거부합니다.
- `sql/explain_queries.sql`: 핵심 조회 쿼리 6종의 `EXPLAIN (ANALYZE, BUFFERS)` 일괄 실행 스크립트(B5).
- `scripts/issue-tokens.ps1`: 로컬에서 `JWT_SECRET`으로 HS256 `ACCESS_TOKEN` 150개를 즉시 생성합니다(공개 API Rate Limit 회피).
- `scripts/run-k6.ps1`: 고정 버전 Docker `grafana/k6:2.4.0`을 compose 네트워크(`remake-perf_default`, 기본 `http://perf-backend:8080`)에 연결해 Windows/macOS/리눅스 모두에서 시나리오를 실행하고 요약 JSON을 `backend/perf/results/`에 저장합니다.
- `k6/*.js`:
  - `baseline.js`: 읽기 전용 기준선 (로컬 P2-1).
  - `load-peak.js`: VU 10 → 30 → 50 점진 부하, 조회 80% + 등록·수정·삭제 쓰기 20% 혼합 (P2-2). `QUICK=true`로 단축 리허설 가능.
  - `spike.js`: VU 10 → 100 → 150 → 10 회복 구간 측정 (P2-3, 로컬 전용).
  - `concurrency.js`: 재료 차감(`consume`), 요리 완료(`cook`), 공유 레시피 저장/취소 동시 경합 및 사후 수량 정합성 검증 (P2-4, 로컬 전용).
  - `db-pool.js`: 일반 트래픽 VU 30 + 무거운 집계 조회 VU 20 동시 실행으로 HikariCP(최대 10개) 포화 검증 (P2-5 / B9, 기본 `DURATION=30s`, 로컬 전용).
  - `events-burst.js`: `/api/v1/user/events` 초당 100건 × 60초(단축 시 `DURATION=30s`), 요청당 이벤트 1개로 유실 검증 (P1-4 / B6, 로컬 전용). 150명에게 초당 100건을 나눠 보내면 이벤트 호출 제한(회원당 1분 30회)을 넘으므로 `PERF_RATE_LIMIT_ENABLED=false`로 compose를 띄웁니다.
  - `events-batch.js`: 프론트 트래커처럼 50개 묶음으로 보내 묶음 저장 비용을 잽니다. 기본 초당 20요청 × 60초(`RATE`, `DURATION`, `BATCH`로 변경). `session_id = 'perf-events-batch-<RUN_ID>'` 행 수가 `RATE × 초 × BATCH`와 같은지 확인합니다. `PERF_RATE_LIMIT_ENABLED=false`로 compose를 띄웁니다 (로컬 전용).
  - `events-rate-limit.js`: 회원 한 명이 1분에 120번(`PER_MINUTE`) 60초 동안 보냅니다. 호출 제한을 켜면(기본) 1분 창마다 30번은 202, 나머지는 `Retry-After`가 붙은 `429 RATE_LIMITED`입니다. 창은 시계의 분 단위라 60초 실행은 보통 두 창에 걸쳐 202가 합쳐 최대 60번입니다. `session_id = 'perf-events-limit-<RUN_ID>'` 행을 분별로 세면 1,500행씩이어야 합니다 (로컬 전용).
  - `upload-oom.js`: 9.6MB 더미 JPEG 30건 동시 영수증 등록(`/api/v1/user/receipts`) 메모리 검증 (로컬 전용).
  - `ocr-scan-oom.js`: 9.6MB 더미 JPEG 30건 동시 OCR 스캔(`/api/v1/user/receipts/scan`) 2GB OOM 검증 (P1-6 / B8, 로컬 전용).
  - `ai-recipe-isolation.js`: 15 VU AI 레시피 생성 지연 + 20 VU 일반 조회 동시 실행으로 HikariCP/OSIV 격리 검증 (로컬 전용).
  - `meal-plan-queue.js`: 10명 동시 식단표 생성 요청으로 동시 3개(`#509`) 대기열 처리량 검증 (P1-2 / B2, 로컬 전용).

## 로컬 2GB Docker 실행 절차

저장소 루트에서 순서대로 실행합니다. 리눅스·WSL 환경에서는 PowerShell 7+(`pwsh`)를 설치한 뒤 아래 `powershell -ExecutionPolicy Bypass -File` 대신 `pwsh -File`로 실행합니다.

```powershell
# 1. 격리된 성능 전용 DB + 2GB 백엔드 기동
docker compose -f backend/perf/docker-compose.perf.yml up -d --build

# 2. 150명 테스트 계정 및 대량 데이터 시드 (Windows PowerShell 한글 인코딩 깨짐 방지를 위해 docker cp 사용)
docker cp backend/perf/sql/seed_perf.sql remake-perf-postgres:/tmp/seed_perf.sql
docker exec remake-perf-postgres psql -v ON_ERROR_STOP=1 -U remake_perf -d remake_perf -f /tmp/seed_perf.sql

# 3. 로컬 JWT 토큰 파일(.tokens.local.json) 생성
powershell -ExecutionPolicy Bypass -File .\backend\perf\scripts\issue-tokens.ps1 -Mode local

# 4. 핵심 쿼리 인덱스 실행 계획 검증 (P1-3 / B5)
docker cp backend/perf/sql/explain_queries.sql remake-perf-postgres:/tmp/explain_queries.sql
docker exec remake-perf-postgres psql -U remake_perf -d remake_perf -f /tmp/explain_queries.sql

# 5. k6 시나리오 12종 실행 (별도 터미널에서 `docker stats remake-perf-backend` 병행 관찰)
powershell -ExecutionPolicy Bypass -File .\backend\perf\scripts\run-k6.ps1 -Script baseline
powershell -ExecutionPolicy Bypass -File .\backend\perf\scripts\run-k6.ps1 -Script load-peak
powershell -ExecutionPolicy Bypass -File .\backend\perf\scripts\run-k6.ps1 -Script spike
powershell -ExecutionPolicy Bypass -File .\backend\perf\scripts\run-k6.ps1 -Script concurrency
powershell -ExecutionPolicy Bypass -File .\backend\perf\scripts\run-k6.ps1 -Script db-pool
powershell -ExecutionPolicy Bypass -File .\backend\perf\scripts\run-k6.ps1 -Script events-burst
powershell -ExecutionPolicy Bypass -File .\backend\perf\scripts\run-k6.ps1 -Script events-batch
powershell -ExecutionPolicy Bypass -File .\backend\perf\scripts\run-k6.ps1 -Script events-rate-limit
powershell -ExecutionPolicy Bypass -File .\backend\perf\scripts\run-k6.ps1 -Script upload-oom
powershell -ExecutionPolicy Bypass -File .\backend\perf\scripts\run-k6.ps1 -Script ocr-scan-oom
powershell -ExecutionPolicy Bypass -File .\backend\perf\scripts\run-k6.ps1 -Script ai-recipe-isolation
powershell -ExecutionPolicy Bypass -File .\backend\perf\scripts\run-k6.ps1 -Script meal-plan-queue

# 5-1. meal-plan-queue는 202 접수까지만 확인하므로, 완료 상태·소요 시간은 DB에서 확인
docker exec remake-perf-postgres psql -U remake_perf -d remake_perf -c "SELECT status, count(*), round(min(extract(epoch from updated_at - created_at))::numeric, 2) AS min_sec, round(max(extract(epoch from updated_at - created_at))::numeric, 2) AS max_sec FROM meal_plans WHERE created_at >= now() - interval '10 minutes' GROUP BY status;"

# 6. 종료 및 성능 전용 볼륨 정리
docker compose -f backend/perf/docker-compose.perf.yml down -v
```

> 참고: `#526` PR 본문의 초기 측정값 중 `events-burst`는 `DURATION=30s`(3,000건), `db-pool`은 `DURATION=30s`(2,400건) 조건으로 실행한 결과입니다. `db-pool`을 60초 이상 실행할 때는 기본 계정당 분당 120회 Rate Limit에 도달할 수 있으므로, 순수 커넥션 풀 한계만 볼 때는 `PERF_RATE_LIMIT_ENABLED=false`로 compose를 기동하세요. `events-burst`·`events-batch`도 같습니다(이벤트 호출 제한 회원당 1분 30회). `events-rate-limit`은 호출 제한을 켠 채로 실행합니다.
