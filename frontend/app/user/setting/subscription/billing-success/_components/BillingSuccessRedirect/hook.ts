import { useEffect } from "react";
import { useRouter } from "next/navigation";

import { type QueryClient, useQueryClient } from "@tanstack/react-query";

import { isApiError } from "@/api/errors";
import { profileKeys } from "@/api/profile";
import { usageQuotaKeys } from "@/api/usage-quotas";
import { getErrorMessage, getErrorMessageByCode } from "@/lib/error-messages";
import { trackErrorShown } from "@/lib/events";
import { showFlashToast } from "@/lib/flash-toast";

import { subscriptionKeys } from "../../../_api/subscription";
import {
  showPaymentFailedToast,
  type Subscription,
  SUBSCRIPTION_PATH,
} from "../../../_lib/subscription";
import { startSubscription } from "./api";

/**
 * 구독이 시작되면 화면 값은 응답으로 바꾸고, plan·남은 횟수가 바뀐 프로필·사용량은 다시 받는다.
 * 구독을 시작하면 users.plan이 PREMIUM이 되고 남은 생성 횟수가 구독 한도로 바뀐다(SUB-04, SUB-21)
 */
function applyStartedSubscription(queryClient: QueryClient, subscription: Subscription) {
  queryClient.setQueryData(subscriptionKeys.all, subscription);
  void queryClient.invalidateQueries({ queryKey: profileKeys.all });
  void queryClient.invalidateQueries({ queryKey: usageQuotaKeys.all });
}

/**
 * live면 구독 시작(API 59)을 한 번 보내고 결과와 함께 구독 관리로 바꿔 간다.
 * 키가 없거나 실패하면 토스트를 남긴다. 결제를 자동으로 다시 보내지 않는다(SUB-07)
 */
export function useStartSubscriptionOnReturn({
  authKey,
  customerKey,
  live,
}: {
  authKey: string | null;
  customerKey: string | null;
  live: boolean;
}) {
  const router = useRouter();
  const queryClient = useQueryClient();

  useEffect(() => {
    if (!live) return;
    if (!authKey || !customerKey) {
      trackErrorShown("BILLING_AUTH_FAILED");
      showFlashToast(getErrorMessageByCode("BILLING_AUTH_FAILED"), "error", SUBSCRIPTION_PATH);
      router.replace(SUBSCRIPTION_PATH);
      return;
    }
    // 개발 모드에서 effect가 두 번 돌아도 startSubscription이 요청을 한 번만 보내고 같은 결과를 준다.
    // 그래서 정리(cleanup)에서 결과를 버리지 않는다. 버리면 성공한 구독이 아무 일 없던 것처럼 보인다
    void startSubscription({ authKey, customerKey }).then(
      (subscription) => {
        applyStartedSubscription(queryClient, subscription);
        router.replace(SUBSCRIPTION_PATH);
      },
      (error: unknown) => {
        trackErrorShown(error);
        if (isApiError(error) && error.code === "PAYMENT_FAILED") {
          showPaymentFailedToast();
        } else {
          showFlashToast(getErrorMessage(error), "error", SUBSCRIPTION_PATH);
        }
        // ALREADY_SUBSCRIBED 등으로 서버 상태가 화면과 다를 수 있어 구독 관리에서 다시 받는다
        void queryClient.invalidateQueries({ queryKey: subscriptionKeys.all });
        router.replace(SUBSCRIPTION_PATH);
      },
    );
  }, [live, authKey, customerKey, router, queryClient]);
}
