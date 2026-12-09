import { Suspense } from "react";
import type { Metadata } from "next";

import { PageTransition } from "@/components/PageTransition/PageTransition";

import { ConnectedReceiptItemEdit } from "./_components/ReceiptItemEditContainer/ConnectedReceiptItemEdit";

export const metadata: Metadata = {
  title: "재료 수정",
  robots: { index: false },
};

/** p3.3.1 영수증 재료 수정. */
export default function ReceiptItemEditPage() {
  return (
    <PageTransition>
      <Suspense fallback={null}>
        <ConnectedReceiptItemEdit />
      </Suspense>
    </PageTransition>
  );
}
