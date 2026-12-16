/**
 * P1-4 (B6): 이벤트 대량 저장 유실 검증 (초당 100건 × 1분 = 6,000건)
 *
 * - /api/v1/user/events 는 202 Accepted 를 반환한다. 회원당 1분 30회 이벤트 호출 제한이 있어
 *   150명에게 초당 100건을 나눠 보내면 한도를 넘는다. PERF_RATE_LIMIT_ENABLED=false로 띄운 백엔드에서 실행한다.
 * - 실행 후 DB에서 session_id = 'perf-events-<RUN_ID>' 행 수와 전송 건수를 비교해 유실 0건을 확인한다.
 */
import http from 'k6/http';
import { check } from 'k6';
import { BASE_URL, authParams, pickUser, recordResponse } from './lib/common.js';

const RATE = Number(__ENV.RATE || 100);
const DURATION = __ENV.DURATION || '60s';
const RUN_ID = __ENV.RUN_ID || String(Date.now());

export const options = {
  scenarios: {
    events_burst: {
      executor: 'constant-arrival-rate',
      rate: RATE,
      timeUnit: '1s',
      duration: DURATION,
      preAllocatedVUs: 30,
      maxVUs: 100,
    },
  },
  thresholds: {
    http_req_failed: ['rate==0'],
    http_req_duration: ['p(95)<500'],
    remake_server_5xx: ['count==0'],
  },
};

export function setup() {
  console.log(`[events-burst] session_id=perf-events-${RUN_ID} (테스트 종료 후 DB count 확인용)`);
  return { runId: RUN_ID };
}

export default function (data) {
  const user = pickUser(__VU);
  const payload = JSON.stringify({
    events: [
      {
        name: 'screen_viewed',
        sessionId: `perf-events-${data.runId}`,
        screen: 'fridge',
        properties: {
          screen_name: 'fridge',
          previous_screen: 'home',
        },
        occurredAt: new Date().toISOString(),
      },
    ],
  });

  const res = http.post(
    `${BASE_URL}/api/v1/user/events`,
    payload,
    authParams(user, 'fridge', { endpoint: 'events_ingest', kind: 'write' }),
  );
  recordResponse(res, 'events_ingest', [202]);
  if (res.status === 202) {
    check(res, {
      'event accepted == 1': (r) => Number(r.json('accepted')) === 1,
    });
  }
}
