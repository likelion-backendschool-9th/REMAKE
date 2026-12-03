/**
 * P1-6 (B8): 2GB 메모리 컨테이너 대용량 멀티파트 업로드 동시 30건 OOM 재검증
 *
 * - 9.6MB 더미 JPEG(유효한 SOI/EOI 시그니처 포함)를 30 VU가 동시에 1회씩
 *   POST /api/v1/user/receipts 로 업로드한다.
 * - 반드시 로컬 2GB Docker 환경에서만 실행한다 (공용 운영 서버 절대 금지).
 */
import http from 'k6/http';
import {
  BASE_URL,
  futureDate,
  kstToday,
  pickUser,
  recordResponse,
} from './lib/common.js';

const VUS = Number(__ENV.VUS || 30);
const FILE_SIZE_MB = Number(__ENV.FILE_SIZE_MB || 9.6);
const RUN_ID = __ENV.RUN_ID || String(Date.now());

// init 단계에서 1회만 생성해 VU 간 공유
function buildDummyJpeg(sizeBytes) {
  const buf = new Uint8Array(sizeBytes);
  // JPEG SOI + APP0(JFIF) 헤더
  buf[0] = 0xff;
  buf[1] = 0xd8;
  buf[2] = 0xff;
  buf[3] = 0xe0;
  buf[4] = 0x00;
  buf[5] = 0x10;
  buf[6] = 0x4a; // J
  buf[7] = 0x46; // F
  buf[8] = 0x49; // I
  buf[9] = 0x46; // F
  buf[10] = 0x00;
  buf[11] = 0x01;
  buf[12] = 0x01;
  // JPEG EOI
  buf[sizeBytes - 2] = 0xff;
  buf[sizeBytes - 1] = 0xd9;
  return buf.buffer;
}

const dummyImage = buildDummyJpeg(Math.floor(FILE_SIZE_MB * 1024 * 1024));

export const options = {
  scenarios: {
    concurrent_uploads: {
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
  const payloadJson = JSON.stringify({
    storeName: '메모리테스트마트',
    storeCode: 'EMART',
    purchasedOn: kstToday(),
    purchasedTime: '12:00',
    receiptNumber: `OOM-${RUN_ID}-${__VU}`,
    items: [
      {
        name: '양파',
        categoryCode: 'VEGETABLE',
        storage: 'PANTRY',
        amount: 2,
        confirmedUnit: 'EA',
        price: 3000,
        expirationDate: futureDate(14),
      },
    ],
  });

  const formData = {
    image: http.file(dummyImage, `receipt-${__VU}.jpg`, 'image/jpeg'),
    payload: http.file(payloadJson, 'payload.json', 'application/json'),
  };

  const res = http.post(`${BASE_URL}/api/v1/user/receipts`, formData, {
    headers: {
      Cookie: `ACCESS_TOKEN=${user.accessToken}`,
      'X-Client-Platform': 'WEB',
      'X-App-Version': 'perf-test',
      'X-Screen': 'receipt_register',
    },
    tags: { endpoint: 'receipt_upload', kind: 'write' },
    timeout: '60s',
  });

  recordResponse(res, 'receipt_upload', [201]);
}
