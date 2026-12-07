"use client";

import { useEffect, useRef, useState } from "react";
import Image from "next/image";
import Link from "next/link";

import { AltArrowDownIcon } from "@solar-icons/react/linear";

import { EmptyState } from "@/components/EmptyState/EmptyState";
import { useLiquidGlass } from "@/components/LiquidGlass/useLiquidGlass";
import { ListErrorState } from "@/components/ListErrorState/ListErrorState";
import { MainHeader } from "@/components/MainHeader/MainHeader";
import { Skeleton } from "@/components/Skeleton/Skeleton";
import { useIsClient } from "@/hooks/useIsClient";
import { todayInKst } from "@/lib/dayjs";
import { getErrorMessage } from "@/lib/error-messages";
import { track } from "@/lib/events";
import { formatDateRange, formatNumber, formatWon } from "@/lib/format";
import type { GlassEffect } from "@/lib/liquid-glass";
import { MAIN_TABS, NOTIFICATIONS_HREF, SETTINGS_HREF } from "@/lib/navigation";
import { useNoticeBarQuery } from "@/lib/queries/notifications";
import { useReceiptMonthQuery } from "@/lib/queries/receipts";

import { StoreBadge } from "../../../_components/StoreBadge/StoreBadge";
import { useReceiptCapture } from "../../../_lib/capture";
import {
  averageDiffParts,
  formatPurchaseDay,
  formatReceiptMonthLabel,
  monthOffset,
  type ReceiptMonth,
  recentMonths,
  toReceiptMonth,
} from "../../_lib/receipts";
import { ReceiptMonthSheet } from "../ReceiptMonthSheet/ReceiptMonthSheet";

import styles from "./ReceiptsContainer.module.css";

const RECEIPTS_PATH = "/user/receipt/receipts";
const PATTERNS_PATH = "/user/receipt/patterns";

type ReceiptsContainerProps = {
  /** 실제 화면(/user/receipt/receipts)에서 켠다. 켜면 고른 달 영수증(API 22)을 서버에서 받고, 꺼 두면 아래 값(미리보기)만 쓴다 */
  live?: boolean;
  /** 그 달 영수증(API 22). 없으면 불러오는 중. 마크업 확인용 값은 미리보기(app/dev)에서만 넘긴다 */
  receiptMonth?: ReceiptMonth;
  /** 가장 급한 알림 한 줄(API 43). 없으면 알림 띠를 그리지 않는다 */
  notice?: { message: string; unreadCount: number };
  /** 오늘("2026-11-24"). 미리보기용, 기본은 화면을 연 날(월 선택지 6개를 만든다) */
  today?: string;
  /** 월 선택 시트를 처음부터 연다. 미리보기용 */
  initialMonthSheetOpen?: boolean;
};

/**
 * p3 영수증. 위: 영수증 촬영 카드, 이미지 업로드·소비 패턴 카드(6개월 보관 안내). 아래: 전체 영수증(월 선택·월 합계·
 * 평균 차이·주차별 영수증, 제목 없이 월 버튼부터). 영수증 줄을 누르면 영수증 상세(domain-rules 3).
 * 상태: 기본(p3-영수증) / 불러오는 중(p3-영수증-스켈레톤) / 빈 리스트(p3-영수증-빈 리스트) / 날짜 선택(p3-영수증-날짜 선택).
 */
/** 피그마 p3-영수증 촬영 카드(5782:3015)의 GLASS: 굴절 0.8, 깊이 10, 빛 0°(위) 1, 분산 0.5, 흐림 0 */
const SCAN_CARD_GLASS: GlassEffect = {
  refraction: 0.8,
  depth: 10,
  dispersion: 0.5,
  lightAngle: 0,
  lightIntensity: 1,
  frost: 0,
};

export function ReceiptsContainer({
  live = false,
  receiptMonth,
  notice,
  today,
  initialMonthSheetOpen = false,
}: ReceiptsContainerProps) {
  const { openCamera, openUpload, preparingPhoto } = useReceiptCapture();
  const {
    ref: scanCardRef,
    style: scanCardStyle,
    layers: scanCardLayers,
  } = useLiquidGlass<HTMLButtonElement>(SCAN_CARD_GLASS, { fallbackBlur: 2 });
  const noticeBar = useNoticeBarQuery({ enabled: notice === undefined });
  const bannerNotice = notice ?? noticeBar.notice;
  // 월 선택지·이번 달은 오늘 날짜가 필요한데, 미리 그리는 화면에서는 시계를 읽지 않는다(cacheComponents). 브라우저에서만 그린다
  const isClient = useIsClient();

  return (
    <>
      <MainHeader
        tabs={MAIN_TABS}
        activeHref={RECEIPTS_PATH}
        settingsHref={SETTINGS_HREF}
        notice={bannerNotice && { ...bannerNotice, href: NOTIFICATIONS_HREF }}
        isNoticeLoading={noticeBar.isLoading}
      />
      <main className={styles.main}>
        <div className={styles.top}>
          <button
            ref={scanCardRef}
            type="button"
            onClick={openCamera}
            disabled={preparingPhoto !== null}
            className={styles.scan}
            style={scanCardStyle}
          >
            {scanCardLayers}
            <span className={styles.scanLabel}>쉽고 빠르게 재료 담기</span>
            <span className={styles.scanTitle}>
              {preparingPhoto === "camera" ? "사진 준비 중" : "영수증으로 재료 등록 하기"}
            </span>
            <Image
              src="/images/receipt/scan-camera.webp"
              alt=""
              width={63}
              height={63}
              className={styles.scanImage}
              priority
            />
          </button>

          <section className={styles.tools} aria-label="영수증 도구">
            <div className={styles.toolRow}>
              <span className={styles.toolName}>
                <span className={styles.toolIcon} aria-hidden="true">
                  <Image src="/images/receipt/upload-album.svg" alt="" width={22} height={22} />
                </span>
                영수증 이미지 업로드
              </span>
              <button
                type="button"
                onClick={openUpload}
                disabled={preparingPhoto !== null}
                className={styles.toolButton}
              >
                {preparingPhoto === "upload" ? "사진 준비 중" : "첨부하기"}
              </button>
            </div>
            <div className={styles.toolRow}>
              <span className={styles.toolName}>
                <span className={styles.toolIcon} aria-hidden="true">
                  <Image src="/images/receipt/pattern-sparkle.svg" alt="" width={22} height={22} />
                </span>
                소비 패턴 확인하기
              </span>
              <Link href={PATTERNS_PATH} className={styles.toolButton} data-tone="soft">
                확인하기
              </Link>
            </div>
            <p className={styles.retention}>영수증은 구매일로부터 6개월 동안 보관돼요</p>
          </section>
        </div>

        <section className={styles.list} aria-label="전체 영수증">
          {live ? (
            isClient ? (
              <LiveReceiptMonthView today={today} initialMonthSheetOpen={initialMonthSheetOpen} />
            ) : (
              <ReceiptListSkeleton />
            )
          ) : receiptMonth ? (
            <PreviewReceiptMonthView
              receiptMonth={receiptMonth}
              today={today}
              initialMonthSheetOpen={initialMonthSheetOpen}
            />
          ) : (
            <ReceiptListSkeleton />
          )}
        </section>
      </main>
    </>
  );
}

/** 피그마 p3-영수증-스켈레톤. 월 이름도 회색 자리로 둔다(미리 그리는 화면에서 오늘 날짜를 읽지 않음) */
function ReceiptListSkeleton() {
  return (
    <div className={styles.skeleton} aria-busy="true">
      <Skeleton width="4.625rem" height="1.0625rem" />
      <ListBodySkeleton />
    </div>
  );
}

/** 월 아래 합계·주차·줄 자리. 달을 바꿔 새 값을 받는 동안에도 월 버튼은 그대로 두고 이 자리만 회색으로 그린다 */
function ListBodySkeleton() {
  return (
    <>
      <div className={styles.skeletonSummary}>
        <Skeleton width="9.4375rem" height="1.375rem" />
        <Skeleton width="9.4375rem" height="0.8125rem" />
      </div>
      <Skeleton width="11.125rem" height="0.8125rem" />
      <Skeleton width="100%" height="2.75rem" />
    </>
  );
}

/** 미리보기(app/dev): 받아 둔 한 달 값만 그린다. 다른 달을 고르면 그 달은 빈 목록이다 */
function PreviewReceiptMonthView({
  receiptMonth,
  today: todayProp,
  initialMonthSheetOpen,
}: {
  receiptMonth: ReceiptMonth;
  today?: string;
  initialMonthSheetOpen: boolean;
}) {
  const [today] = useState(() => todayProp ?? todayInKst());
  const [month, setMonth] = useState(receiptMonth.month);
  const [isMonthSheetOpen, setIsMonthSheetOpen] = useState(initialMonthSheetOpen);

  return (
    <>
      <ReceiptMonthPanel
        month={month}
        data={month === receiptMonth.month ? receiptMonth : null}
        onOpenMonthSheet={() => setIsMonthSheetOpen(true)}
      />
      {/* 피그마 p3-영수증-날짜 선택 */}
      {isMonthSheetOpen && (
        <ReceiptMonthSheet
          month={month}
          months={recentMonths(today)}
          onClose={() => setIsMonthSheetOpen(false)}
          onConfirm={(value) => {
            setMonth(value);
            setIsMonthSheetOpen(false);
          }}
        />
      )}
    </>
  );
}

/**
 * 실제 화면의 목록. 이번 달부터 시작해 고른 달을 그때그때 받는다(API 22). 달이 바뀌면 쿼리 키가 달라
 * 이전 달 값이 새 달에 섞이지 않고, 새 값이 올 때까지 그 자리만 회색으로 둔다.
 * 오늘은 서버와 같은 KST 날짜로 센다.
 */
function LiveReceiptMonthView({
  today: todayProp,
  initialMonthSheetOpen,
}: {
  today?: string;
  initialMonthSheetOpen: boolean;
}) {
  const [today] = useState(() => todayProp ?? todayInKst());
  const [month, setMonth] = useState(() => today.slice(0, 7));
  const [isMonthSheetOpen, setIsMonthSheetOpen] = useState(initialMonthSheetOpen);
  const query = useReceiptMonthQuery(month);
  const data = query.data ? toReceiptMonth(query.data) : undefined;

  // E35: 화면이 열리거나 달을 바꿨을 때 그 달 값이 오면 한 번(같은 달을 다시 받아도 다시 보내지 않음)
  const trackedMonth = useRef<string | null>(null);
  useEffect(() => {
    if (!data || trackedMonth.current === month) return;
    trackedMonth.current = month;
    track("receipt_list_viewed", {
      month_offset: monthOffset(month, today),
      has_comparison: data.averageDiffAmount !== null,
    });
  }, [data, month, today]);

  return (
    <>
      <ReceiptMonthPanel
        month={month}
        data={data}
        isError={query.isError && !data}
        error={query.error}
        onRetry={() => void query.refetch()}
        onOpenMonthSheet={() => setIsMonthSheetOpen(true)}
      />
      {/* 피그마 p3-영수증-날짜 선택 */}
      {isMonthSheetOpen && (
        <ReceiptMonthSheet
          month={month}
          months={recentMonths(today)}
          onClose={() => setIsMonthSheetOpen(false)}
          onConfirm={(value) => {
            setMonth(value);
            setIsMonthSheetOpen(false);
          }}
        />
      )}
    </>
  );
}

/**
 * 고른 달의 월 버튼·합계·평균 차이와 주차별 영수증. data가 undefined면 불러오는 중, null이면 그 달 값이 없는 것(빈 목록).
 * isError면 목록 자리에 오류와 다시 시도를 보이고 월 버튼은 남겨 다른 달을 고를 수 있게 한다.
 */
function ReceiptMonthPanel({
  month,
  data,
  isError = false,
  error,
  onRetry,
  onOpenMonthSheet,
}: {
  month: string;
  data: ReceiptMonth | null | undefined;
  isError?: boolean;
  error?: unknown;
  onRetry?: () => void;
  onOpenMonthSheet: () => void;
}) {
  const isLoading = data === undefined && !isError;
  const isEmpty = !data || data.weeks.length === 0;

  return (
    <>
      <div className={styles.summary}>
        <button
          type="button"
          className={styles.monthButton}
          aria-haspopup="dialog"
          onClick={onOpenMonthSheet}
        >
          {formatReceiptMonthLabel(month)}
          <AltArrowDownIcon className={styles.monthArrow} aria-hidden="true" />
        </button>
        {!isEmpty && data && (
          <>
            <p className={styles.total}>
              {formatNumber(data.totalAmount)}
              <span className={styles.totalUnit}>원</span>
            </p>
            {data.averageDiffAmount !== null && <AverageDiff diff={data.averageDiffAmount} />}
          </>
        )}
      </div>

      {isError ? (
        <ListErrorState
          className={styles.empty}
          message={getErrorMessage(error)}
          onRetry={onRetry}
        />
      ) : isLoading ? (
        <div className={styles.loading} aria-busy="true">
          <ListBodySkeleton />
        </div>
      ) : isEmpty ? (
        // 피그마 p3-영수증-빈 리스트
        <EmptyState className={styles.empty}>
          {Number(month.slice(5, 7))}월에 등록한 영수증이 없어요
        </EmptyState>
      ) : (
        <div className={styles.weeks}>
          {data.weeks.map((week) => (
            <section key={week.startDate} className={styles.week} aria-label={week.label}>
              <div className={styles.weekHeader}>
                <p className={styles.weekLabel}>
                  {week.label}
                  <span className={styles.weekRange}>
                    {formatDateRange(week.startDate, week.endDate)}
                  </span>
                </p>
                <p className={styles.weekTotal}>{formatWon(week.totalAmount)}</p>
              </div>
              <ul className={styles.receipts}>
                {week.receipts.map((receipt) => (
                  <li key={receipt.id}>
                    <Link href={`${RECEIPTS_PATH}/${receipt.id}`} className={styles.receipt}>
                      <StoreBadge storeCode={receipt.storeCode} decorative />
                      <span className={styles.receiptText}>
                        <span className={styles.storeName}>{receipt.storeName}</span>
                        <span className={styles.receiptMeta}>
                          {formatPurchaseDay(receipt.purchasedOn)} 식재료 {receipt.itemCount}개
                        </span>
                      </span>
                      <span className={styles.receiptAmount}>{formatWon(receipt.totalAmount)}</span>
                    </Link>
                  </li>
                ))}
              </ul>
            </section>
          ))}
        </div>
      )}
    </>
  );
}

/** "내 평균보다 25,000원 더 썼어요". 금액만 강조: 더 썼으면 빨강(피그마 text/error), 덜 썼으면 파랑(피그마 없음, 제안) */
function AverageDiff({ diff }: { diff: number }) {
  const parts = averageDiffParts(diff);
  if (!parts) return <p className={styles.average}>내 평균과 같게 썼어요</p>;
  return (
    <p className={styles.average}>
      내 평균보다{" "}
      <span className={styles.averageAmount} data-over={parts.isOver || undefined}>
        {parts.amount}
      </span>{" "}
      {parts.isOver ? "더" : "덜"} 썼어요
    </p>
  );
}
