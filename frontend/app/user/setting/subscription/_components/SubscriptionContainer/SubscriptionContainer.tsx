"use client";

import { useId, useState } from "react";
import Image from "next/image";
import { useRouter } from "next/navigation";

import { Badge } from "@/components/Badge/Badge";
import { BottomBar } from "@/components/BottomBar/BottomBar";
import { Button } from "@/components/Button/Button";
import { Checkbox } from "@/components/Checkbox/Checkbox";
import { ConfirmModal } from "@/components/ConfirmModal/ConfirmModal";
import { Drawer } from "@/components/Drawer/Drawer";
import { LegalDocument } from "@/components/LegalDocument/LegalDocument";
import { ResultState } from "@/components/ResultState/ResultState";
import { Skeleton } from "@/components/Skeleton/Skeleton";
import { SubHeader } from "@/components/SubHeader/SubHeader";
import { TextButton } from "@/components/TextButton/TextButton";
import { isApiError } from "@/lib/api/errors";
import { cx } from "@/lib/cx";
import { getErrorMessage, getErrorMessageByCode } from "@/lib/error-messages";
import { track, trackErrorShown } from "@/lib/events";
import { showFlashToast } from "@/lib/flash-toast";
import { formatFullDate, formatWon } from "@/lib/format";

import {
  useCancelSubscriptionMutation,
  usePrepareBillingAuthMutation,
  useSubscriptionQuery,
} from "../../_lib/queries";
import {
  BENEFITS,
  PAYMENT_TERMS,
  showPaymentFailedToast,
  type Subscription,
} from "../../_lib/subscription";
import { openBillingAuth, TossBillingUnavailableError } from "../../_lib/toss-billing";

import styles from "./SubscriptionContainer.module.css";

/** 해지 예약(API 60) 성공 토스트. 혜택은 다음 결제일 전날까지 유지된다(domain-rules 1, SUB-11). 문구는 제안 */
const CANCEL_SCHEDULED_TOAST = "구독 해지를 예약했어요. 다음 결제일 전까지 혜택은 그대로예요";

type SubscriptionContainerProps = {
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
};

/**
 * p1.3.4 구독 관리. 구독 전이면 결제 약관 동의 후 "구독 결제", 구독 중이면 "구독 중" 배지와 "구독 해지하기".
 * 상태: 구독 전(p1.3.4-구독하기) / 약관 동의 / 결제 약관 드로워 / 구독 중(p1.3.4-구독 해지) / 해지 확인 모달(p1.3.4-구독혜지 모달).
 * 해지 예약(CANCELED) 뒤에도 피그마 구독 해지 화면을 그대로 쓴다(#170 결정). 결제 실패는 billing-fail에서 돌아와 토스트로 알린다.
 * 구독 결제(#169): E83 → API 58 → 토스 카드 등록 창 → billing-success에서 API 59. 해지: API 60(E87은 서버가 기록).
 */
export function SubscriptionContainer({
  live = false,
  subscription: previewSubscription,
  defaultAgreed = false,
  initialOpenTerms = false,
  initialOpenCancel = false,
}: SubscriptionContainerProps) {
  const router = useRouter();
  const titleId = useId();
  const benefitsTitleId = useId();
  const agreeId = useId();
  const [isAgreed, setIsAgreed] = useState(defaultAgreed);
  const [isTermsOpen, setIsTermsOpen] = useState(initialOpenTerms);
  const [isCancelOpen, setIsCancelOpen] = useState(initialOpenCancel);
  // API 58부터 토스 창이 뜨거나 이동할 때까지. 버튼을 다시 누르지 못하게 막는다(SUB-09 더블 클릭)
  const [isOpeningCheckout, setIsOpeningCheckout] = useState(false);
  const query = useSubscriptionQuery({ enabled: live });
  const prepareBillingAuth = usePrepareBillingAuthMutation();
  const cancelSubscription = useCancelSubscriptionMutation();
  const subscription = live ? query.data : previewSubscription;
  // 해지 예약(CANCELED) 뒤에도 구독 중과 같은 피그마 구독 해지 화면을 쓴다(#170 결정, 별도 화면 없음)
  const isSubscribed = subscription !== undefined && subscription.status !== "NONE";

  const showApiError = (error: unknown) => {
    trackErrorShown(error);
    showFlashToast(getErrorMessage(error), "error");
  };

  const handleSubscribe = async () => {
    if (!live || isOpeningCheckout) return;
    setIsOpeningCheckout(true);
    track("subscription_checkout_started");
    try {
      const billingAuth = await prepareBillingAuth.mutateAsync();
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
    cancelSubscription.mutate(undefined, {
      onSuccess: () => showFlashToast(CANCEL_SCHEDULED_TOAST),
      onError: showApiError,
    });
  };

  if (live && query.isError && !query.data) {
    return (
      <>
        <SubHeader title="구독 관리" />
        <main className={styles.state}>
          <ResultState
            variant="error"
            title="구독 정보를 불러오지 못했어요"
            description={getErrorMessage(query.error)}
            action={<Button onClick={() => void query.refetch()}>다시 시도</Button>}
          />
        </main>
      </>
    );
  }

  return (
    <>
      <SubHeader title="구독 관리" backHref="/user/setting/profile" />
      <main className={styles.main}>
        <section
          className={styles.summary}
          aria-labelledby={titleId}
          aria-busy={!subscription || undefined}
        >
          <h2 id={titleId} className={styles.titleRow}>
            <span className={styles.icon} aria-hidden="true">
              <Image src="/images/premium-sparkle.svg" alt="" width={18} height={18} />
            </span>
            <span className={styles.brand}>REMAKE</span>
            <span className={styles.plan}>프리미엄 멤버십</span>
            {isSubscribed && <Badge tone="primary">구독 중</Badge>}
          </h2>
          <dl className={styles.info}>
            <div className={styles.infoRow}>
              <dt className={styles.infoLabel}>다음 결제일</dt>
              <dd className={styles.infoValue}>
                {/* 구독 전에는 API 57이 "오늘 구독하면 다음 결제일"을 주지만 피그마(12/8)대로 결제 전이라고만 보인다 */}
                {subscription ? (
                  isSubscribed ? (
                    subscription.nextBillingDate ? (
                      formatFullDate(subscription.nextBillingDate)
                    ) : (
                      "-"
                    )
                  ) : (
                    "결제하지 않았어요"
                  )
                ) : (
                  <Skeleton width="6rem" height="1.25rem" />
                )}
              </dd>
            </div>
            <div className={styles.infoRow}>
              <dt className={styles.infoLabel}>결제 금액</dt>
              <dd className={styles.infoValue}>
                {subscription ? (
                  formatWon(subscription.price)
                ) : (
                  <Skeleton width="4rem" height="1.25rem" />
                )}
              </dd>
            </div>
          </dl>
        </section>

        <section className={styles.benefits} aria-labelledby={benefitsTitleId}>
          <h2 id={benefitsTitleId} className={styles.benefitsTitle}>
            리메이크 프리미엄의 특별한 혜택
          </h2>
          <ul className={styles.benefitList}>
            {BENEFITS.map((benefit) => (
              <li key={benefit.label} className={styles.benefit}>
                <div className={styles.benefitHead}>
                  <span className={styles.benefitImage}>
                    <Image src={benefit.image} alt="" width={50} height={50} />
                  </span>
                  <p className={styles.benefitName}>
                    {benefit.label}
                    <br />
                    {benefit.name} <span className={styles.highlight}>{benefit.highlight}</span>
                  </p>
                </div>
                <p className={styles.benefitDescription}>{benefit.description}</p>
              </li>
            ))}
          </ul>
        </section>
      </main>

      {/* 피그마: 구독 전에만 위로 그림자, 구독 중에는 그림자 없음 */}
      <BottomBar className={cx(styles.bottom, !isSubscribed && styles.bottomShadow)}>
        {isSubscribed ? (
          <Button
            tone="danger"
            disabled={cancelSubscription.isPending}
            onClick={() => setIsCancelOpen(true)}
          >
            구독 해지하기
          </Button>
        ) : (
          <>
            <div className={styles.agree}>
              <Checkbox
                id={agreeId}
                checked={isAgreed}
                onChange={(event) => setIsAgreed(event.target.checked)}
              />
              <label htmlFor={agreeId} className={styles.agreeLabel}>
                결제 약관 동의
              </label>
              <TextButton className={styles.terms} onClick={() => setIsTermsOpen(true)}>
                자세히 보기
              </TextButton>
            </div>
            {/* 결제 약관에 동의해야 결제할 수 있다(정책). 값을 불러오기 전에도 막는다 */}
            <Button
              disabled={!subscription || !isAgreed || isOpeningCheckout}
              onClick={() => void handleSubscribe()}
            >
              구독 결제
            </Button>
          </>
        )}
      </BottomBar>

      {/* 피그마 문구의 "혜지"는 "해지"로 고쳐 쓴다 */}
      <ConfirmModal
        isOpen={isCancelOpen}
        onClose={() => setIsCancelOpen(false)}
        onConfirm={handleCancel}
        title="구독 해지"
        message="구독을 해지하면 다음 결제일에 자동 결제가 이루어지지 않아요. 다시 구독하려면 재결제 과정이 필요해요. 해지할까요?"
        confirmLabel="구독 해지"
        tone="danger"
      />

      <Drawer
        isOpen={isTermsOpen}
        onClose={() => setIsTermsOpen(false)}
        title={PAYMENT_TERMS.title}
      >
        <LegalDocument document={PAYMENT_TERMS} />
      </Drawer>
    </>
  );
}
