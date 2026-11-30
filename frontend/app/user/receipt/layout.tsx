import type { ReactNode } from "react";

import { ReceiptCaptureProvider } from "./_components/ReceiptCaptureProvider/ReceiptCaptureProvider";

export default function ReceiptLayout({ children }: { children: ReactNode }) {
  return <ReceiptCaptureProvider>{children}</ReceiptCaptureProvider>;
}
