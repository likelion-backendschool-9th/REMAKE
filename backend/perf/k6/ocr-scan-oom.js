/**
 * P1-6 (B8 진짜 OCR 스캔 경로): 2GB 메모리 컨테이너에서 9.6MB 영수증 동시 30건 OCR 스캔 OOM 재검증
 *
 * - POST /api/v1/user/receipts/scan 은 image.getBytes() + Base64 인코딩(~13MB 문자열) + JSON 직렬화를 수행한다.
 * - 로컬 perf-mock-gemini(1.5초 지연)로 외부 비용·한도 없이 순수 백엔드 2GB 메모리 OOM 여부를 검증한다.
 * - 반드시 로컬 2GB Docker 환경에서만 실행한다 (공용 운영 서버 절대 금지).
 */
import http from 'k6/http';
import { BASE_URL, pickUser, recordResponse } from './lib/common.js';

const VUS = Number(__ENV.VUS || 30);
const FILE_SIZE_MB = Number(__ENV.FILE_SIZE_MB || 9.6);

function buildDummyJpeg(sizeBytes) {
  const buf = new Uint8Array(sizeBytes);
  buf[0] = 0xff;
  buf[1] = 0xd8;
  buf[2] = 0xff;
  buf[3] = 0xe0;
  buf[4] = 0x00;
  buf[5] = 0x10;
  buf[6] = 0x4a;
  buf[7] = 0x46;
  buf[8] = 0x49;
  buf[9] = 0x46;
  buf[10] = 0x00;
  buf[11] = 0x01;
  buf[12] = 0x01;
  buf[sizeBytes - 2] = 0xff;
  buf[sizeBytes - 1] = 0xd9;
  return buf.buffer;
}

const dummyImage = buildDummyJpeg(Math.floor(FILE_SIZE_MB * 1024 * 1024));

export const options = {
  scenarios: {
    ocr_scan_burst: {
      executor: 'per-vu-iterations',
      vus: VUS,
      iterations: 1,
      maxDuration: '120s',
    },
  },
  thresholds: {
    remake_server_5xx: ['count==0'],
  },
};

export default function () {
  const user = pickUser(__VU);
  const res = http.post(
    `${BASE_URL}/api/v1/user/receipts/scan`,
    { image: http.file(dummyImage, `scan-${__VU}.jpg`, 'image/jpeg') },
    {
      headers: {
        Cookie: `ACCESS_TOKEN=${user.accessToken}`,
        'X-Client-Platform': 'WEB',
        'X-App-Version': 'perf-test',
        'X-Screen': 'receipt_scan',
      },
      tags: { endpoint: 'receipt_scan', kind: 'ai_ocr' },
      timeout: '60s',
    },
  );
  recordResponse(res, 'receipt_scan', [200]);
}
