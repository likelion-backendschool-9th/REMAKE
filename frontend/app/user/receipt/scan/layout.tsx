import type { ReactNode } from "react";

import { ReceiptScanProvider } from "./_components/ReceiptScanProvider/ReceiptScanProvider";

export default function ReceiptScanLayout({ children }: { children: ReactNode }) {
  return <ReceiptScanProvider>{children}</ReceiptScanProvider>;
}
