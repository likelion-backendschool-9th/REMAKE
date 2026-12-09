"use client";

import { useId, useState } from "react";
import Image from "next/image";
import { useRouter } from "next/navigation";

import { AltArrowDownIcon } from "@solar-icons/react/linear";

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
  SUBSCRIPTION_NOTICES,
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
  /** "구독 유의사항"을 처음부터 펼친다. 미리보기용 */
  initialOpenNotice?: boolean;
};

/**
 * p1.3.4 구독 관리. 구독 전이면 결제 약관 동의 후 "구독 결제", 구독 중이면 "구독 중" 배지와 "구독 해지하기".
 * 상태: 구독 전(p1.3.4-구독하기) / 유의사항 펼침(p1.3.4-구독하기-유의사항 펼침) / 약관 동의 / 결제 약관 드로워 /
 * 구독 중(p1.3.4-해지하기) / 해지 확인 모달(p1.3.4-해지하기-모달). 레이아웃은 피그마 12/9 개선안(이용권 카드 + 혜택 박스 + 유의사항 아코디언).
 * 해지 예약(CANCELED) 뒤에도 피그마 구독 해지 화면을 그대로 쓴다(#170 결정). 결제 실패는 billing-fail에서 돌아와 토스트로 알린다.
 * 구독 결제(#169): E83 → API 58 → 토스 카드 등록 창 → billing-success에서 API 59. 해지: API 60(E87은 서버가 기록).
 */
export function SubscriptionContainer({
  live = false,
  subscription: previewSubscription,
  defaultAgreed = false,
  initialOpenTerms = false,
  initialOpenCancel = false,
  initialOpenNotice = false,
}: SubscriptionContainerProps) {
  const router = useRouter();
  const titleId = useId();
  const benefitsTitleId = useId();
  const agreeId = useId();
  const noticeTitleId = useId();
  const noticeListId = useId();
  const [isNoticeOpen, setIsNoticeOpen] = useState(initialOpenNotice);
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
          className={styles.section}
          aria-labelledby={titleId}
          aria-busy={!subscription || undefined}
        >
          {/* 피그마 해지하기 프레임은 구독하기 문구를 그대로 두었다. 구독 중이면 이용 중 문구와 다음 결제일로 바꿔 보인다 */}
          <h2 id={titleId} className={styles.sectionTitle}>
            {isSubscribed ? "이용 중인 이용권" : "가입할 이용권"}
          </h2>
          <div className={styles.card}>
            <div className={styles.cardTop}>
              <div className={styles.brandRow}>
                <SparkleIcon />
                <Badge tone="primary">REMAKE 프리미엄</Badge>
                {isSubscribed && (
                  <Badge tone="primary">{isCancelScheduled ? "해지 예약" : "구독 중"}</Badge>
                )}
              </div>
              <p className={styles.planName}>월간 멤버십</p>
              <p className={styles.planDescription}>
                {isSubscribed
                  ? "프리미엄 혜택을 이용하고 있어요"
                  : "구독하면 오늘부터 바로 혜택이 적용돼요"}
              </p>
            </div>
            <dl className={styles.info}>
              <div className={styles.infoRow}>
                <dt className={styles.infoLabel}>결제 주기</dt>
                <dd className={styles.infoValue}>
                  {isCancelScheduled ? "해지 예약 · 자동 결제 없음" : "매월 자동 결제"}
                </dd>
              </div>
              <div className={styles.infoRow}>
                <dt className={styles.infoLabel}>
                  {isCancelScheduled ? "이용 종료일" : isSubscribed ? "다음 결제일" : "첫 결제일"}
                </dt>
                <dd className={styles.infoValue}>
                  {subscription ? (
                    isCancelScheduled ? (
                      // 혜택은 다음 결제일 전날까지(API 60). 서버가 그 날짜를 currentPeriodEnd로 준다
                      subscription.currentPeriodEnd ? (
                        formatFullDate(subscription.currentPeriodEnd)
                      ) : (
                        "-"
                      )
                    ) : isSubscribed ? (
                      subscription.nextBillingDate ? (
                        formatFullDate(subscription.nextBillingDate)
                      ) : (
                        "-"
                      )
                    ) : (
                      "오늘 (결제 즉시)"
                    )
                  ) : (
                    <Skeleton width="6rem" height="1.25rem" />
                  )}
                </dd>
              </div>
              <div className={styles.infoRow}>
                <dt className={styles.infoLabel}>결제 금액</dt>
                <dd className={styles.price}>
                  {subscription ? (
                    `월 ${formatWon(subscription.price)}`
                  ) : (
                    <Skeleton width="5rem" height="1.375rem" />
                  )}
                </dd>
              </div>
            </dl>
          </div>
        </section>

        <section className={styles.section} aria-labelledby={benefitsTitleId}>
          <h2 id={benefitsTitleId} className={styles.sectionTitle}>
            프리미엄 혜택
            <SparkleIcon />
          </h2>
          <ul className={styles.benefitList}>
            {BENEFITS.map((benefit) => (
              <li key={benefit.title} className={styles.benefit}>
                <p className={styles.benefitTitle}>{benefit.title}</p>
                <p className={styles.benefitDescription}>{benefit.description}</p>
              </li>
            ))}
          </ul>
        </section>

        <section className={styles.notice} aria-labelledby={noticeTitleId}>
          <h2 className={styles.noticeHeading}>
            <button
              type="button"
              id={noticeTitleId}
              className={styles.noticeToggle}
              aria-expanded={isNoticeOpen}
              aria-controls={noticeListId}
              onClick={() => setIsNoticeOpen((open) => !open)}
            >
              구독 유의사항
              <AltArrowDownIcon
                className={cx(styles.noticeArrow, isNoticeOpen && styles.noticeArrowOpen)}
                aria-hidden="true"
              />
            </button>
          </h2>
          <ul id={noticeListId} className={styles.noticeList} hidden={!isNoticeOpen}>
            {SUBSCRIPTION_NOTICES.map((notice) => (
              <li key={notice} className={styles.noticeItem}>
                {notice}
              </li>
            ))}
          </ul>
        </section>
      </main>

      {/* 피그마 12/9 개선안: 구독하기·해지하기 모두 위로 그림자 */}
      <BottomBar className={styles.bottom}>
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

/** 피그마 "영수증 횟수": 연파랑 원 24 + 그라데이션 별 14(설정 화면과 같은 그림) */
function SparkleIcon() {
  return (
    <span className={styles.sparkle} aria-hidden="true">
      <Image src="/images/premium-sparkle.svg" alt="" width={14} height={14} />
    </span>
  );
}
