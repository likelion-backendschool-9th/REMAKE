import type { Metadata } from "next";

import { PageTransition } from "@/components/PageTransition/PageTransition";

import { ReceiptsContainer } from "./_components/ReceiptsContainer/ReceiptsContainer";

export const metadata: Metadata = {
  title: "영수증",
  robots: { index: false },
};

/** p3 영수증 */
export default function ReceiptsPage() {
  return (
    <PageTransition>
      <ReceiptsContainer live />
    </PageTransition>
  );
}
