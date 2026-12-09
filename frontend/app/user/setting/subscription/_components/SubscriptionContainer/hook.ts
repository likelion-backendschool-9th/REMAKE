import { useState } from "react";
import { useRouter } from "next/navigation";

import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";

import { isApiError } from "@/api/errors";
import { getErrorMessage, getErrorMessageByCode } from "@/lib/error-messages";
import { track, trackErrorShown } from "@/lib/events";
import { showFlashToast } from "@/lib/flash-toast";

import { subscriptionKeys } from "../../_api/subscription";
import { showPaymentFailedToast, type Subscription } from "../../_lib/subscription";
import { openBillingAuth, TossBillingUnavailableError } from "../../_lib/toss-billing";
import { cancelSubscription, fetchSubscription, prepareBillingAuth } from "./api";

/** 해지 예약(API 60) 성공 토스트. 혜택은 다음 결제일 전날까지 유지된다(domain-rules 1, SUB-11). 문구는 제안 */
const CANCEL_SCHEDULED_TOAST = "구독 해지를 예약했어요. 다음 결제일 전까지 혜택은 그대로예요";

/** 내 구독(API 57) */
function useSubscriptionQuery(options: { enabled: boolean }) {
  return useQuery({
    queryKey: subscriptionKeys.all,
    queryFn: () => fetchSubscription(),
    enabled: options.enabled,
  });
}

/** 카드 등록 창 초기값(API 58) */
function usePrepareBillingAuthMutation() {
  return useMutation({ mutationFn: () => prepareBillingAuth() });
}

/**
 * 해지 예약(API 60). 응답이 API 57과 같은 모양이라 그대로 캐시에 넣는다.
 * plan은 다음 결제일까지 PREMIUM이라 프로필은 두고 간다
 */
function useCancelSubscriptionMutation() {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: () => cancelSubscription(),
    onSuccess: (subscription) => queryClient.setQueryData(subscriptionKeys.all, subscription),
  });
}

export type SubscriptionContainerOptions = {
  /** true면 서버 값(API 57)을 불러오고 구독 결제·해지를 실제로 한다. 미리보기(app/dev)는 끈다 */
  live?: boolean;
  /** 미리보기 값. 없으면 불러오는 중으로 그린다(live면 쓰지 않는다) */
  subscription?: Subscription;
  /** 결제 약관 동의 체크. 미리보기용, 기본 해제 */
  defaultAgreed?: boolean;
  /** 결제 약관 드로워를 처음부터 연다. 미리보기용 */
  initialOpenTerms?: boolean;
  /** 구독 해지 확인 모달을 처음부터 연다. 미리보기용 */
  initialOpenCancel?: boolean;
  /** "구독 유의사항"을 처음부터 펼친다. 미리보기용 */
  initialOpenNotice?: boolean;
};

/**
 * 구독 관리의 상태와 동작: 구독 조회(API 57), 약관 동의·드로워·유의사항 펼침, 해지 모달.
 * 구독 결제(#169): E83 → API 58 → 토스 카드 등록 창 → billing-success에서 API 59. 해지: API 60(E87은 서버가 기록).
 */
export function useSubscriptionContainer({
  live = false,
  subscription: previewSubscription,
  defaultAgreed = false,
  initialOpenTerms = false,
  initialOpenCancel = false,
  initialOpenNotice = false,
}: SubscriptionContainerOptions) {
  const router = useRouter();
  const [isNoticeOpen, setIsNoticeOpen] = useState(initialOpenNotice);
  const [isAgreed, setIsAgreed] = useState(defaultAgreed);
  const [isTermsOpen, setIsTermsOpen] = useState(initialOpenTerms);
  const [isCancelOpen, setIsCancelOpen] = useState(initialOpenCancel);
  // API 58부터 토스 창이 뜨거나 이동할 때까지. 버튼을 다시 누르지 못하게 막는다(SUB-09 더블 클릭)
  const [isOpeningCheckout, setIsOpeningCheckout] = useState(false);
  const query = useSubscriptionQuery({ enabled: live });
  const prepareBillingAuthMutation = usePrepareBillingAuthMutation();
  const cancelSubscriptionMutation = useCancelSubscriptionMutation();
  const subscription = live ? query.data : previewSubscription;
  // 해지 예약(CANCELED) 뒤에도 구독 중과 같은 피그마 구독 해지 화면을 쓴다(#170 결정, 별도 화면 없음)
  const isSubscribed = subscription !== undefined && subscription.status !== "NONE";
  // 해지 예약은 다음 결제일에 결제 없이 끝난다(결제 약관 3조). 자동 결제·다음 결제일 대신 종료 안내를 보인다
  const isCancelScheduled = subscription?.status === "CANCELED";

  const showApiError = (error: unknown) => {
    trackErrorShown(error);
    showFlashToast(getErrorMessage(error), "error");
  };

  const handleSubscribe = async () => {
    if (!live || isOpeningCheckout) return;
    setIsOpeningCheckout(true);
    track("subscription_checkout_started");
    try {
      const billingAuth = await prepareBillingAuthMutation.mutateAsync();
      // 토스 창을 열면 토스가 billing-success·billing-fail로 이동시킨다. 개발 모드 가짜 등록만 주소를 돌려준다
      const path = await openBillingAuth(billingAuth.customerKey);
      if (path) router.replace(path);
    } catch (error) {
      if (isApiError(error)) {
        showApiError(error);
        // 다른 탭·기기에서 먼저 구독한 경우. 구독 중 화면으로 바뀌게 다시 받는다(errors.md ALREADY_SUBSCRIBED)
        if (error.code === "ALREADY_SUBSCRIBED") void query.refetch();
      } else if (error instanceof TossBillingUnavailableError) {
        trackErrorShown("PAYMENT_UPSTREAM_ERROR");
        showFlashToast(getErrorMessageByCode("PAYMENT_UPSTREAM_ERROR"), "error");
      } else {
        // 토스 창을 닫거나 창에서 실패한 경우. billing-fail 복귀와 같은 "결제 실패" 토스트(#170)
        showPaymentFailedToast();
      }
    } finally {
      setIsOpeningCheckout(false);
    }
  };

  const handleCancel = () => {
    setIsCancelOpen(false);
    if (!live) return;
    // 성공하면 응답(status CANCELED)이 캐시에 들어가고, 해지 예약 뒤에도 이 화면을 그대로 쓴다(#170).
    // 화면 모양이 그대로라 처리됐는지 알 수 있게 짧은 토스트를 띄운다(PR #708 리뷰, 문구는 제안)
    cancelSubscriptionMutation.mutate(undefined, {
      onSuccess: () => showFlashToast(CANCEL_SCHEDULED_TOAST),
      onError: showApiError,
    });
  };

  return {
    subscription,
    isSubscribed,
    isCancelScheduled,
    /** 구독 정보를 처음부터 받지 못함. 없으면 null */
    loadError:
      live && query.isError && !query.data
        ? { message: getErrorMessage(query.error), retry: () => void query.refetch() }
        : null,
    isNoticeOpen,
    toggleNotice: () => setIsNoticeOpen((open) => !open),
    isAgreed,
    setIsAgreed,
    isTermsOpen,
    openTerms: () => setIsTermsOpen(true),
    closeTerms: () => setIsTermsOpen(false),
    isCancelOpen,
    openCancel: () => setIsCancelOpen(true),
    closeCancel: () => setIsCancelOpen(false),
    isCanceling: cancelSubscriptionMutation.isPending,
    isOpeningCheckout,
    subscribe: () => void handleSubscribe(),
    cancel: handleCancel,
  };
}
