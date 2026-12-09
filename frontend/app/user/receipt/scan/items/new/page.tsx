import { Suspense } from "react";
import type { Metadata } from "next";

import { PageTransition } from "@/components/PageTransition/PageTransition";

import { ConnectedReceiptItemAdd } from "./_components/ReceiptItemAddContainer/ConnectedReceiptItemAdd";

export const metadata: Metadata = {
  title: "재료 추가",
  robots: { index: false },
};

/** p3.3.2 영수증 재료 추가 */
export default function ReceiptItemAddPage() {
  return (
    <PageTransition>
      <Suspense fallback={null}>
        <ConnectedReceiptItemAdd />
      </Suspense>
    </PageTransition>
  );
}
