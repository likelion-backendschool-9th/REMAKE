/**
 * 회원 한 명이 이벤트 API를 몰아서 부를 때 막히는지 확인한다.
 *
 * - 기본: 한 회원이 1분에 120번(초당 2번) × 60초, 요청마다 50개.
 *   정상 프론트는 30초마다 한 번 꼴(1분 약 2번)이라 이만큼 부르는 건 비정상 사용이다.
 * - 이벤트 전용 제한(회원당 1분 30회)이 있으면 1분 창마다 202는 30번, 나머지는 429 RATE_LIMITED(Retry-After 포함)여야 한다.
 *   창은 시계의 분(00초~59초) 단위라 60초 실행은 보통 두 창에 걸친다. 그래서 202는 합쳐 최대 60번이다.
 * - PERF_RATE_LIMIT_ENABLED=true(기본)로 띄운 백엔드에서 실행한다.
 * - 실행 후 DB에서 session_id = 'perf-events-limit-<RUN_ID>' 행을 분별로 센다. 분마다 1,500행(30번 × 50개)이어야 한다.
 */
import http from 'k6/http';
import { check } from 'k6';
import { Counter } from 'k6/metrics';
import { BASE_URL, authParams, recordResponse, users } from './lib/common.js';

const PER_MINUTE = Number(__ENV.PER_MINUTE || 120);
const DURATION = __ENV.DURATION || '60s';
const BATCH = Number(__ENV.BATCH || 50);
const USER_INDEX = Number(__ENV.USER_INDEX || 0);
const RUN_ID = __ENV.RUN_ID || String(Date.now());

const accepted = new Counter('remake_events_requests_accepted');
const limited = new Counter('remake_events_requests_limited');

export const options = {
  scenarios: {
    one_user: {
      executor: 'constant-arrival-rate',
      rate: PER_MINUTE,
      timeUnit: '1m',
      duration: DURATION,
      preAllocatedVUs: 5,
      maxVUs: 20,
    },
  },
  thresholds: {
    remake_server_5xx: ['count==0'],
  },
};

export function setup() {
  console.log(`[events-rate-limit] session_id=perf-events-limit-${RUN_ID} user=${users[USER_INDEX].loginId} ${PER_MINUTE}/min`);
  return { runId: RUN_ID };
}

export default function (data) {
  const user = users[USER_INDEX];
  const now = new Date().toISOString();
  const events = Array.from({ length: BATCH }, () => ({
    name: 'screen_viewed',
    sessionId: `perf-events-limit-${data.runId}`,
    screen: 'fridge',
    properties: { screen_name: 'fridge', previous_screen: 'home' },
    occurredAt: now,
  }));
  const res = http.post(
    `${BASE_URL}/api/v1/user/events`,
    JSON.stringify({ events }),
    authParams(user, 'fridge', { endpoint: 'events_rate_limit', kind: 'write' }),
  );
  recordResponse(res, 'events_rate_limit', [202, 429]);
  if (res.status === 202) accepted.add(1);
  if (res.status === 429) {
    limited.add(1);
    check(res, { 'Retry-After on 429': (r) => Number(r.headers['Retry-After']) > 0 });
  }
}
