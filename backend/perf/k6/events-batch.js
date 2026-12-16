/**
 * 이벤트 묶음 저장 비용 측정 (프론트 실제 전송과 같은 50개 묶음)
 *
 * - 프론트 트래커는 이벤트를 큐에 모아 최대 50개씩 /api/v1/user/events로 보낸다(frontend/app/_lib/events/tracker.ts).
 *   events-burst.js는 요청당 1개라 묶음 저장 비용을 재지 못해 따로 둔다.
 * - 기본: 초당 20요청 × 60초 × 50개 = 60,000건. RATE·DURATION·BATCH로 바꾼다.
 * - 회원당 이벤트 호출 제한(1분 30회)에 걸리지 않게 저장 비용만 재려면 PERF_RATE_LIMIT_ENABLED=false로 띄운다.
 * - 실행 후 DB에서 session_id = 'perf-events-batch-<RUN_ID>' 행 수가 RATE × 초 × BATCH와 같은지 확인한다.
 */
import http from 'k6/http';
import { check } from 'k6';
import { Counter } from 'k6/metrics';
import { BASE_URL, authParams, recordResponse, users } from './lib/common.js';

const RATE = Number(__ENV.RATE || 20);
const DURATION = __ENV.DURATION || '60s';
const BATCH = Number(__ENV.BATCH || 50);
const RUN_ID = __ENV.RUN_ID || String(Date.now());

const acceptedEvents = new Counter('remake_events_accepted');

const SCREENS = ['fridge', 'cart', 'recipe_home', 'meal_calendar', 'receipt_list'];

export const options = {
  scenarios: {
    events_batch: {
      executor: 'constant-arrival-rate',
      rate: RATE,
      timeUnit: '1s',
      duration: DURATION,
      preAllocatedVUs: 50,
      maxVUs: 200,
    },
  },
  thresholds: {
    http_req_failed: ['rate==0'],
    remake_server_5xx: ['count==0'],
  },
};

export function setup() {
  console.log(`[events-batch] session_id=perf-events-batch-${RUN_ID} rate=${RATE}/s batch=${BATCH}`);
  return { runId: RUN_ID };
}

export default function (data) {
  // 같은 회원에 몰리지 않게 요청마다 회원을 고른다
  const user = users[Math.floor(Math.random() * users.length)];
  const now = new Date().toISOString();
  const events = [];
  for (let i = 0; i < BATCH; i += 1) {
    const screen = SCREENS[i % SCREENS.length];
    events.push({
      name: 'screen_viewed',
      sessionId: `perf-events-batch-${data.runId}`,
      screen,
      properties: { screen_name: screen, previous_screen: SCREENS[(i + 1) % SCREENS.length] },
      occurredAt: now,
    });
  }
  const res = http.post(
    `${BASE_URL}/api/v1/user/events`,
    JSON.stringify({ events }),
    authParams(user, 'fridge', { endpoint: 'events_batch', kind: 'write' }),
  );
  recordResponse(res, 'events_batch', [202]);
  if (res.status === 202) {
    acceptedEvents.add(Number(res.json('accepted')));
    check(res, { [`accepted == ${BATCH}`]: (r) => Number(r.json('accepted')) === BATCH });
  }
}
