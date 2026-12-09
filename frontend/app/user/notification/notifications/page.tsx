import type { Metadata } from "next";

import { PageTransition } from "@/components/PageTransition/PageTransition";

import { NotificationsScreen } from "./_components/NotificationsScreen/NotificationsScreen";

export const metadata: Metadata = {
  title: "알림",
  robots: { index: false },
};

/** p6 알림 */
export default function NotificationsPage() {
  return (
    <PageTransition>
      <NotificationsScreen />
    </PageTransition>
  );
}
