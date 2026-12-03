import { SharedArray } from 'k6/data';
import { check } from 'k6';
import { Counter } from 'k6/metrics';

export const BASE_URL = (__ENV.BASE_URL || 'http://host.docker.internal:18080').replace(/\/$/, '');
const TOKENS_PATH = __ENV.TOKENS_FILE || '/perf/.tokens.local.json';

export const rateLimitedCount = new Counter('remake_rate_limited');
export const serverErrorCount = new Counter('remake_server_5xx');

export const users = new SharedArray('perf_users', () => {
  const raw = JSON.parse(open(TOKENS_PATH).replace(/^\uFEFF/, ''));
  if (!raw || !Array.isArray(raw.users) || raw.users.length === 0) {
    throw new Error(`유효한 토큰이 없습니다: ${TOKENS_PATH}`);
  }
  return raw.users;
});

export function pickUser(vuNumber) {
  return users[(vuNumber - 1) % users.length];
}

export function authParams(user, screen, tags = {}) {
  return {
    headers: {
      Cookie: `ACCESS_TOKEN=${user.accessToken}`,
      'Content-Type': 'application/json',
      'X-Client-Platform': 'WEB',
      'X-App-Version': 'perf-test',
      'X-Screen': screen,
    },
    tags,
  };
}

export function kstToday() {
  const now = new Date(Date.now() + 9 * 60 * 60 * 1000);
  return now.toISOString().slice(0, 10);
}

export function kstCurrentMonth() {
  return kstToday().slice(0, 7);
}

export function futureDate(days) {
  const target = new Date(Date.now() + (days * 24 + 9) * 60 * 60 * 1000);
  return target.toISOString().slice(0, 10);
}

export function recordResponse(res, label, expectedStatuses = [200]) {
  if (res.status === 429) {
    rateLimitedCount.add(1);
  }
  if (res.status >= 500 || res.status === 0) {
    serverErrorCount.add(1);
  }
  return check(res, {
    [`${label} status ok`]: (r) => expectedStatuses.includes(r.status),
  });
}
