// #383은 이 훅의 capture.image와 capture.scanMethod로 OCR을 요청한다.
// 형제인 영수증 목록에서도 선택하므로 상태의 소유자는 공통 부모 receipt의 Provider다.
export type { ReceiptCapture, ScanMethod } from "../../_lib/capture";
export { useReceiptCapture as useScanCapture } from "../../_lib/capture";
