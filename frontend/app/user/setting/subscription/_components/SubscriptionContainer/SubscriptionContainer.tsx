"use client";

import { useId } from "react";
import Image from "next/image";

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
import { cx } from "@/lib/cx";
import { formatFullDate, formatWon } from "@/lib/format";

import { BENEFITS, PAYMENT_TERMS, SUBSCRIPTION_NOTICES } from "../../_lib/subscription";
import { type SubscriptionContainerOptions, useSubscriptionContainer } from "./hook";

import styles from "./subscriptionContainer.module.css";

/**
 * p1.3.4 구독 관리. 구독 전이면 결제 약관 동의 후 "구독 결제", 구독 중이면 "구독 중" 배지와 "구독 해지하기".
 * 상태: 구독 전(p1.3.4-구독하기) / 유의사항 펼침(p1.3.4-구독하기-유의사항 펼침) / 약관 동의 / 결제 약관 드로워 /
 * 구독 중(p1.3.4-해지하기) / 해지 확인 모달(p1.3.4-해지하기-모달). 레이아웃은 피그마 12/9 개선안(이용권 카드 + 혜택 박스 + 유의사항 아코디언).
 * 해지 예약(CANCELED) 뒤에도 피그마 구독 해지 화면을 그대로 쓴다(#170 결정). 결제 실패는 billing-fail에서 돌아와 토스트로 알린다.
 * 구독 결제(#169): E83 → API 58 → 토스 카드 등록 창 → billing-success에서 API 59. 해지: API 60(E87은 서버가 기록).
 */
export function SubscriptionContainer(options: SubscriptionContainerOptions) {
  const titleId = useId();
  const benefitsTitleId = useId();
  const agreeId = useId();
  const noticeTitleId = useId();
  const noticeListId = useId();
  const sub = useSubscriptionContainer(options);
  const { subscription, isSubscribed, isCancelScheduled, isNoticeOpen, isAgreed } = sub;

  if (sub.loadError) {
    return (
      <>
        <SubHeader title="구독 관리" />
        <main className={styles.state}>
          <ResultState
            variant="error"
            title="구독 정보를 불러오지 못했어요"
            description={sub.loadError.message}
            action={<Button onClick={sub.loadError.retry}>다시 시도</Button>}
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
              onClick={sub.toggleNotice}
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
          <Button tone="danger" disabled={sub.isCanceling} onClick={sub.openCancel}>
            구독 해지하기
          </Button>
        ) : (
          <>
            <div className={styles.agree}>
              <Checkbox
                id={agreeId}
                checked={isAgreed}
                onChange={(event) => sub.setIsAgreed(event.target.checked)}
              />
              <label htmlFor={agreeId} className={styles.agreeLabel}>
                결제 약관 동의
              </label>
              <TextButton className={styles.terms} onClick={sub.openTerms}>
                자세히 보기
              </TextButton>
            </div>
            {/* 결제 약관에 동의해야 결제할 수 있다(정책). 값을 불러오기 전에도 막는다 */}
            <Button
              disabled={!subscription || !isAgreed || sub.isOpeningCheckout}
              onClick={sub.subscribe}
            >
              구독 결제
            </Button>
          </>
        )}
      </BottomBar>

      {/* 피그마 문구의 "혜지"는 "해지"로 고쳐 쓴다 */}
      <ConfirmModal
        isOpen={sub.isCancelOpen}
        onClose={sub.closeCancel}
        onConfirm={sub.cancel}
        title="구독 해지"
        message="구독을 해지하면 다음 결제일에 자동 결제가 이루어지지 않아요. 다시 구독하려면 재결제 과정이 필요해요. 해지할까요?"
        confirmLabel="구독 해지"
        tone="danger"
      />

      <Drawer isOpen={sub.isTermsOpen} onClose={sub.closeTerms} title={PAYMENT_TERMS.title}>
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
