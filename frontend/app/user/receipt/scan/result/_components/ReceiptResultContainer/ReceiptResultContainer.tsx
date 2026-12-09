"use client";

import { useId, useState } from "react";
import { useRouter } from "next/navigation";

import { AddIcon } from "@solar-icons/react/linear";
import { PenIcon } from "@solar-icons/react/outline";

import { Button } from "@/components/Button/Button";
import { ExpiryLabel } from "@/components/ExpiryLabel/ExpiryLabel";
import { IconButton } from "@/components/IconButton/IconButton";
import { InfoBox } from "@/components/InfoBox/InfoBox";
import { IngredientRow } from "@/components/IngredientRow/IngredientRow";
import { Skeleton } from "@/components/Skeleton/Skeleton";
import { SubHeader } from "@/components/SubHeader/SubHeader";
import { useHasTestSession } from "@/hooks/useHasTestSession";
import { todayInKst } from "@/lib/dayjs";
import { formatWon } from "@/lib/format";
import { formatAmount, getIngredientImage, getStorage } from "@/lib/ingredients";
import { pushForward, replaceBack } from "@/lib/nav-transition";

import { StoreBadge } from "../../../../_components/StoreBadge/StoreBadge";
import {
  applyScanInfoEdit,
  formatScanPurchase,
  getExpiry,
  needsQuantityConfirmation,
  RESULT_NOTICE,
  SCAN_ITEM_NEW_PATH,
  SCAN_PATH,
  type ScanInfoEdit,
  scanItemEditHref,
  type ScanResult,
  sumScanPrice,
  toPurchaseInput,
  toReceiptPayload,
} from "../../../_lib/scan";
import { ReceiptInfoSheet } from "../ReceiptInfoSheet/ReceiptInfoSheet";

import styles from "./ReceiptResultContainer.module.css";

type ReceiptResultContainerProps = {
  /** OCR 결과(API 20). 없으면 분석 중(최대 30초). 마크업 확인용 값은 미리보기(app/dev)에서만 넘긴다 */
  result?: ScanResult;
  isSubmitting?: boolean;
  onRegister?: () => void;
  /** 오늘("2026-11-24"). 미리보기용, 기본은 화면을 연 날(소비기한 D-N 계산) */
  today?: string;
  /** 매장명·구매일을 고쳤을 때(등록 전 상태에 반영). 없으면(미리보기) 이 화면 안에서만 바꾼다 */
  onEditInfo?: (info: ScanInfoEdit) => void;
  /** 처음부터 열어 둘 수정 시트. 미리보기용 */
  initialSheet?: InfoSheet | null;
};

type InfoSheet = "store" | "purchase";

/**
 * p3.3 OCR 결과("영수증"). 위 회색 영역에 영수증 정보(마트·구매일·식재료 금액), 아래에 냉장고에 추가할 식재료 목록
 * (보관 위치·양·가격, 소비기한, > 수정)과 소비기한 추정 안내. "+"는 재료 추가(p3.3.2), 아래 "영수증 다시 찍기"는 재촬영.
 * 등록 전에는 아무것도 저장하지 않는다. 등록하지 않고 나가면 결과를 버린다(blueprint Receipt flow).
 * 매장명·구매일은 늘 보이고, OCR이 못 읽은 칸만 눌러서 고친다(#321, 12/03 결정). 못 읽었으면 안내 문구 + 연필, 비어 있으면 등록 버튼이 꺼진다.
 * 상태: 기본(p3.3-ocr 결과) / 분석 중(p3.3-ocr 결과-스켈레톤) / 매장명·구매일 못 읽음 / 매장명 수정 / 구매일 수정.
 * 피그마 11/27 개편으로 ⋮ 시트는 없어졌다.
 */
export function ReceiptResultContainer({
  result,
  today,
  isSubmitting = false,
  onRegister,
  onEditInfo,
  initialSheet = null,
}: ReceiptResultContainerProps) {
  const router = useRouter();
  const [infoSheet, setInfoSheet] = useState<InfoSheet | null>(initialSheet);
  // 미리보기는 고친 값을 이 화면 안에서만 들고 있는다. 실제 화면은 onEditInfo로 등록 전 상태(ReceiptScanProvider)를 고친다
  const [localResult, setLocalResult] = useState<ScanResult | undefined>(undefined);
  const shownResult = onEditInfo ? result : (localResult ?? result);
  const editInfo = (info: ScanInfoEdit) => {
    setInfoSheet(null);
    if (onEditInfo) onEditInfo(info);
    else if (shownResult) setLocalResult(applyScanInfoEdit(shownResult, info));
  };
  // 테스트 중에는 테스트 영수증만 쓰므로 다시 찍기를 숨긴다(#480)
  const isTesting = useHasTestSession();
  const titleId = useId();
  const itemCount = shownResult?.items.length ?? 0;
  const quantityNoticeId = useId();
  const unconfirmed = shownResult?.items.filter(needsQuantityConfirmation) ?? [];
  const quantityNotice =
    unconfirmed.length === 1
      ? `${unconfirmed[0].name}의 수량 확인이 필요해요. 재료를 눌러 수량을 수정해 주세요.`
      : unconfirmed.length > 1
        ? `수량 확인이 필요한 식재료가 ${unconfirmed.length}개 있어요. 재료를 눌러 수량을 수정해 주세요.`
        : null;

  return (
    <>
      <div className={styles.summaryArea}>
        <SubHeader
          title="영수증"
          className={styles.header}
          onBack={() => {
            if (!isSubmitting) replaceBack(router, "/user/receipt/receipts");
          }}
        />
        {shownResult ? (
          <ScanSummary
            result={shownResult}
            disabled={isSubmitting}
            onEditStore={() => setInfoSheet("store")}
            onEditPurchase={() => setInfoSheet("purchase")}
          />
        ) : (
          <ScanSummarySkeleton />
        )}
      </div>

      <main className={styles.main} aria-busy={!shownResult || undefined}>
        <section aria-labelledby={titleId}>
          <div className={styles.sectionHead}>
            <h2 id={titleId} className={styles.sectionTitle}>
              냉장고에 추가할 식재료
              {shownResult && <span className={styles.count}>{itemCount}</span>}
            </h2>
            <IconButton
              icon={<AddIcon />}
              iconSize={20}
              label="식재료 추가"
              disabled={!shownResult || isSubmitting}
              onClick={() => pushForward(router, SCAN_ITEM_NEW_PATH)}
            />
          </div>
          {shownResult ? (
            <ResultItems result={shownResult} today={today} isSubmitting={isSubmitting} />
          ) : (
            // 피그마 p3.3-ocr 결과-스켈레톤: 재료 줄 자리 2개(50 칸 행, 사이 5)
            <div className={styles.skeletons}>
              <Skeleton width="100%" height="4.125rem" />
              <Skeleton width="100%" height="4.125rem" />
            </div>
          )}
        </section>
        <div id={quantityNoticeId} role="status" aria-live="polite" aria-atomic="true">
          {quantityNotice && (
            <InfoBox variant="inline" className={styles.quantityNotice}>
              {quantityNotice}
            </InfoBox>
          )}
        </div>
      </main>

      <div className={styles.footer}>
        {/* TODO(#543): 재촬영은 지금 OCR 결과를 버린다(receipt_result_abandoned). 확인 모달을 띄울지는 #250에서 정하고 #543에서 만든다 */}
        {!isTesting && (
          <button
            type="button"
            disabled={isSubmitting}
            className={styles.rescan}
            onClick={() => replaceBack(router, SCAN_PATH)}
          >
            영수증 다시 찍기
          </button>
        )}
        {/* 수량 미확정·필수 영수증 정보 누락 시 등록을 막는다. */}
        <Button
          disabled={!shownResult || !toReceiptPayload(shownResult)}
          aria-describedby={quantityNotice ? quantityNoticeId : undefined}
          isLoading={isSubmitting}
          onClick={onRegister}
        >
          식재료 {itemCount}개 등록하기
        </Button>
      </div>

      {shownResult && infoSheet === "store" && (
        <ReceiptInfoSheet
          kind="store"
          defaultValue={shownResult.storeName ?? ""}
          onClose={() => setInfoSheet(null)}
          onConfirm={(storeName) => editInfo({ storeName })}
        />
      )}
      {shownResult && infoSheet === "purchase" && (
        <ReceiptInfoSheet
          kind="purchase"
          defaultValue={toPurchaseInput(shownResult.purchasedOn, shownResult.purchasedTime)}
          today={today ?? todayInKst()}
          onClose={() => setInfoSheet(null)}
          onConfirm={editInfo}
        />
      )}
    </>
  );
}

/**
 * 위 회색 영역: 마트(배지 + 이름), 구매일, 구분선 아래 식재료 금액(식재료 품목 가격 합. 영수증 전체 총액이 아니라서 "총 금액" 대신 이 이름을 쓴다).
 * OCR이 못 읽은 마트·구매일만 눌러서 고친다(연필). OCR이 읽은 값은 고칠 수 없다(#321, 12/03 결정).
 * 못 읽었으면 피그마 p3.3-ocr 결과-구매일, 매장명 읽지 못했을 경우(6318:5504) 문구 + 연필. 사용자가 채운 값도 다시 고칠 수 있다
 */
function ScanSummary({
  result,
  disabled,
  onEditStore,
  onEditPurchase,
}: {
  result: ScanResult;
  disabled: boolean;
  onEditStore: () => void;
  onEditPurchase: () => void;
}) {
  const hasStore = Boolean(result.storeName?.trim());
  const editable = result.ocrMissing ?? { storeName: !hasStore, purchase: !result.purchasedOn };
  const storeContent = (
    <>
      {hasStore && <StoreBadge storeCode={result.storeCode} decorative />}
      <span className={styles.storeName}>
        {hasStore ? result.storeName : "매장 정보를 읽을 수 없어요"}
      </span>
    </>
  );
  const purchaseText = result.purchasedOn
    ? formatScanPurchase(result.purchasedOn, result.purchasedTime)
    : "현재 구매일을 읽을 수 없어요";

  return (
    <div className={styles.summary}>
      {editable.storeName ? (
        <button
          type="button"
          className={styles.store}
          data-empty={!hasStore || undefined}
          disabled={disabled}
          onClick={onEditStore}
        >
          {storeContent}
          <PenIcon className={styles.storePen} aria-hidden="true" />
          <span className={styles.srOnly}> 매장명 수정</span>
        </button>
      ) : (
        <div className={styles.store}>{storeContent}</div>
      )}
      <dl className={styles.facts}>
        <div className={styles.fact}>
          <dt>구매일</dt>
          <dd>
            {editable.purchase ? (
              <button
                type="button"
                className={styles.purchase}
                disabled={disabled}
                onClick={onEditPurchase}
              >
                {purchaseText}
                <PenIcon className={styles.purchasePen} aria-hidden="true" />
                <span className={styles.srOnly}> 구매일 수정</span>
              </button>
            ) : (
              purchaseText
            )}
          </dd>
        </div>
      </dl>
      <div className={styles.total}>
        <span className={styles.totalLabel}>식재료 금액</span>
        <span className={styles.totalAmount}>{formatWon(sumScanPrice(result.items))}</span>
      </div>
    </div>
  );
}

/** 피그마 p3.3-ocr 결과-스켈레톤: 배지·이름 자리, 구매일 값 자리, 식재료 금액 값 자리(글자 이름은 그대로) */
function ScanSummarySkeleton() {
  return (
    <div className={styles.summary}>
      <div className={styles.store} data-skeleton="true">
        <Skeleton width="2.75rem" height="2.75rem" />
        <Skeleton width="13rem" height="1.5rem" />
      </div>
      <dl className={styles.facts}>
        <div className={styles.fact}>
          <dt>구매일</dt>
          <dd>
            <Skeleton width="9.4375rem" height="1.25rem" />
          </dd>
        </div>
      </dl>
      <div className={styles.total}>
        <span className={styles.totalLabel}>식재료 금액</span>
        <Skeleton width="5.8125rem" height="1.625rem" />
      </div>
    </div>
  );
}

/** 값이 온 뒤의 목록. D-N을 셀 오늘 날짜는 이때 읽는다(cacheComponents) */
function ResultItems({
  result,
  today: todayProp,
  isSubmitting,
}: {
  result: ScanResult;
  today?: string;
  isSubmitting: boolean;
}) {
  const [today] = useState(() => todayProp ?? todayInKst());

  return (
    <>
      <ul className={styles.items} aria-label="인식한 식재료">
        {result.items.map((item, index) => {
          const expiry = getExpiry(item.expirationDate, today);
          return (
            // OCR 품목은 id가 없다(API 20). 수정 화면도 순서로 찾는다
            <li key={index}>
              <IngredientRow
                name={item.name}
                imageSrc={getIngredientImage(item.categoryCode, item.imageUrl)}
                imageFrame="square"
                description={
                  <>
                    {getStorage(item.storage).place}
                    <Separator />
                    {needsQuantityConfirmation(item) ? (
                      // 양을 못 읽은 품목(api-summary #173). 수정 화면에서 넣는다
                      <span className={styles.unmeasured}>수량 측정 불가</span>
                    ) : (
                      formatAmount(item.amount!, item.unit)
                    )}
                    {item.price !== null && (
                      <>
                        <Separator />
                        {formatWon(item.price)}
                      </>
                    )}
                  </>
                }
                trailing={<ExpiryLabel status={expiry.status} text={expiry.text} />}
                editHref={isSubmitting ? undefined : scanItemEditHref(index)}
                className={styles.item}
              />
            </li>
          );
        })}
      </ul>
      <InfoBox variant="section" className={styles.notice}>
        {RESULT_NOTICE}
      </InfoBox>
    </>
  );
}

/** 설명 사이 가운데 점(피그마 지름 2 원). 읽을 때는 " · " */
function Separator() {
  return <span className={styles.separator}> · </span>;
}
