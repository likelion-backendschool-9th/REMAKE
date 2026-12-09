import type { Metadata } from "next";

import { PageTransition } from "@/components/PageTransition/PageTransition";

import { ReceiptScanContainer } from "./_components/ReceiptScanContainer/ReceiptScanContainer";

export const metadata: Metadata = {
  title: "영수증 촬영",
  robots: { index: false },
};

export default function ReceiptScanPage() {
  return (
    <PageTransition>
      <ReceiptScanContainer />
    </PageTransition>
  );
}
