import { Suspense } from "react";
import type { Metadata } from "next";

import { ReportDetailScreen } from "./_components/ReportDetailScreen/ReportDetailScreen";

export const metadata: Metadata = {
  title: "신고 상세",
  robots: { index: false },
};

/** a4.1 신고 상세. cacheComponents에서는 params를 Suspense 안에서 읽는다(receipts 상세와 같은 방식) */
export default function AdminReportDetailPage({
  params,
}: {
  params: Promise<{ sharedRecipeId: string }>;
}) {
  return (
    <Suspense>
      <ReportDetailContent params={params} />
    </Suspense>
  );
}

async function ReportDetailContent({ params }: { params: Promise<{ sharedRecipeId: string }> }) {
  const { sharedRecipeId } = await params;
  // 양의 정수가 아니면 잘못된 주소(null)로 보내 실패 화면을 보인다
  const id = /^[1-9]\d*$/.test(sharedRecipeId) ? Number(sharedRecipeId) : null;
  return <ReportDetailScreen key={id ?? "invalid"} sharedRecipeId={id} />;
}
