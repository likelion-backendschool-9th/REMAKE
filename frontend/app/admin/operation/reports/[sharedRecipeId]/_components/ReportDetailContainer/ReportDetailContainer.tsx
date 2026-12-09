"use client";

import Image from "next/image";
import Link from "next/link";

import { ArrowLeftIcon, GalleryIcon } from "@solar-icons/react/linear";

import { Badge } from "@/components/Badge/Badge";
import { Button } from "@/components/Button/Button";
import { ConfirmModal } from "@/components/ConfirmModal/ConfirmModal";
import { InfoBox } from "@/components/InfoBox/InfoBox";
import { TextButton } from "@/components/TextButton/TextButton";
import { Toast } from "@/components/Toast/Toast";

import { AdminCard } from "../../../../../_components/AdminCard/AdminCard";
import { AdminLoadError } from "../../../../../_components/AdminLoadError/AdminLoadError";
import { AdminPageHeader } from "../../../../../_components/AdminPageHeader/AdminPageHeader";
import { ADMIN_PATHS } from "../../../../../_lib/admin-menu";
import {
  getActionCopy,
  getDetailMeta,
  getHandledDescription,
  getNextSanctionNotice,
  getReasonTone,
  REPORT_RESULT_LABEL,
  REPORT_RESULT_TONE,
  type ReportAction,
  type ReportDetail,
  type SanctionLevel,
  summarizeReasons,
} from "../../../_lib/reports";
import { type ReportDetailContainerOptions, useReportDetailContainer } from "./hook";

import styles from "./reportDetailContainer.module.css";

type ReportDetailContainerProps = ReportDetailContainerOptions & {
  /** 신고 상세. 없으면 불러오는 중. 마크업 확인용 값은 미리보기(app/dev)에서만 넘긴다 */
  report?: ReportDetail;
  /** 불러오기 실패 */
  hasError?: boolean;
  /** 불러오기 실패 화면의 "다시 시도" 버튼이 부르는 함수. 없으면 버튼을 그리지 않는다 */
  onRetry?: () => void;
};

/**
 * a4.1 신고 상세. 왼쪽은 글 내용, 오른쪽은 신고 내역과 작성자 제재 상태.
 * 처리 대기면 위반(숨김)·문제 없음·글 삭제 중 하나를 확인창을 거쳐 고르고, 처리 끝난 글은 처리 결과만 보인다.
 * 처리 성공은 결과 토스트, 이미 처리된 글(409)은 안내 토스트 뒤 목록을 새로 받는다(onAction이 캐시를 갱신)
 */
export function ReportDetailContainer({
  report,
  hasError = false,
  onRetry,
  ...options
}: ReportDetailContainerProps) {
  const { action, chooseAction, closeConfirm, confirm, isActionPending, toast } =
    useReportDetailContainer(options);

  return (
    <div className={styles.page}>
      <Link href={ADMIN_PATHS.reports} className={styles.back}>
        <ArrowLeftIcon className={styles.backIcon} aria-hidden="true" />
        신고 목록
      </Link>

      {hasError ? (
        <AdminLoadError title="신고 내용을 불러오지 못했어요" onRetry={onRetry} />
      ) : !report ? (
        <DetailSkeleton />
      ) : (
        <>
          <AdminPageHeader title={report.title} description={getDetailMeta(report)} />

          <div className={styles.body}>
            <RecipeCard report={report} />

            <div className={styles.side}>
              <ReportListCard report={report} />
              <AuthorCard report={report} isPending={isActionPending} onChoose={chooseAction} />
            </div>
          </div>

          {action && (
            <ActionConfirm
              action={action}
              nextLevel={report.nextSanctionLevel}
              isPending={isActionPending}
              onClose={closeConfirm}
              onConfirm={confirm}
            />
          )}
        </>
      )}

      {/* 문구를 바꿔 끼우면 읽히도록 항상 그려 두는 영역(blueprint §6.3) */}
      <div className={styles.toastArea} role="status" aria-live="polite">
        {toast.value && (
          <Toast variant={toast.value.variant} isLeaving={toast.isLeaving} onLeft={toast.remove}>
            {toast.value.message}
          </Toast>
        )}
      </div>
    </div>
  );
}

/**
 * 왼쪽 카드: 사용자에게 보이는 글 그대로(피그마 a4.1 상세 게시글, 폭 460).
 * 제목 줄, 사진, 재료 준비·인분·시간, 재료 칩(부족한 재료는 빨강), 번호 붙은 만드는 방법, 팁 순서
 */
function RecipeCard({ report }: { report: ReportDetail }) {
  const { recipe } = report;

  return (
    <section className={styles.recipe} aria-label="공유 레시피">
      <div className={styles.postHeader}>
        <ArrowLeftIcon className={styles.postBackIcon} aria-hidden="true" />
        <h3 className={styles.postTitle}>{report.title}</h3>
      </div>

      <div className={styles.photo}>
        {recipe.imageUrl ? (
          // 공유 사진은 로그인 쿠키가 필요한 API에서 오므로 Next 이미지 최적화를 거치지 않는다
          <Image
            src={recipe.imageUrl}
            alt={`${report.title} 사진`}
            fill
            sizes="460px"
            unoptimized
            className={styles.image}
          />
        ) : (
          <GalleryIcon className={styles.photoIcon} aria-hidden="true" />
        )}
      </div>

      <div className={styles.meta}>
        <div className={styles.metaLine}>
          <p className={styles.metaTitle}>재료 준비</p>
          <span className={styles.dot} aria-hidden="true" />
          <span className={styles.metaSub}>{recipe.servings}</span>
          <span className={styles.dot} aria-hidden="true" />
          <span className={styles.metaSub}>{recipe.cookingTime}</span>
        </div>

        <ul className={styles.tags}>
          {recipe.ingredients.map((ingredient) => (
            <li
              key={ingredient.name}
              className={ingredient.missing ? styles.tagMissing : styles.tag}
            >
              <span className={styles.tagName}>{ingredient.name}</span>
              <span className={styles.tagAmount}>{ingredient.amount}</span>
            </li>
          ))}
        </ul>
      </div>

      <div className={styles.steps}>
        <h3 className={styles.stepsTitle}>만드는 방법</h3>
        <ol className={styles.stepList}>
          {recipe.steps.map((step, index) => (
            <li key={step} className={styles.step}>
              <span className={styles.stepNumber} aria-hidden="true">
                {index + 1}
              </span>
              {step}
            </li>
          ))}
        </ol>
      </div>

      {recipe.tips.length > 0 && (
        <aside className={styles.tips}>
          <p className={styles.tipsTitle}>Tips!</p>
          <ul className={styles.tipList}>
            {recipe.tips.map((tip) => (
              <li key={tip} className={styles.tipItem}>
                <span className={styles.tipDot} aria-hidden="true" />
                {tip}
              </li>
            ))}
          </ul>
        </aside>
      )}
    </section>
  );
}

/** 오른쪽 위 카드: 신고 사유별 건수와 신고 한 건씩(같은 글은 한 사람이 한 번만 신고) */
function ReportListCard({ report }: { report: ReportDetail }) {
  const reasons = summarizeReasons(report.reports);

  return (
    <AdminCard
      title={`신고 ${report.reports.length}건`}
      meta="같은 글은 한 사람이 한 번만"
      className={styles.sideCard}
    >
      <div className={styles.badges}>
        {reasons.map((reason) => (
          <Badge key={reason.label} tone={getReasonTone(reason.label)}>
            {reason.label} {reason.count}
          </Badge>
        ))}
      </div>

      <ul className={styles.reportList}>
        {report.reports.map((entry) => (
          <li key={`${entry.reportedAt}-${entry.reporterId}`} className={styles.reportRow}>
            <span className={styles.reportText}>
              {entry.reportedAt} · {entry.reason}
            </span>
            <span className={styles.reportMeta}>회원 #{entry.reporterId}</span>
          </li>
        ))}
      </ul>
    </AdminCard>
  );
}

type AuthorCardProps = {
  report: ReportDetail;
  isPending: boolean;
  onChoose: (action: ReportAction) => void;
};

/**
 * 오른쪽 아래 카드: 작성자의 확정된 위반·현재 제재와 처리 영역.
 * 처리 대기면 안내 문구와 처리 버튼, 처리 끝났으면 처리 결과만 보인다
 */
function AuthorCard({ report, isPending, onChoose }: AuthorCardProps) {
  const { author, handled } = report;

  return (
    <AdminCard title="작성자" meta={`회원 #${author.userId}`} className={styles.author}>
      <dl className={styles.facts}>
        <div className={styles.fact}>
          <dt>확정된 위반</dt>
          <dd className={styles.factStrong}>{author.violationCount}회</dd>
        </div>
        <div className={styles.fact}>
          <dt>현재 제재</dt>
          <dd>{author.currentSanction}</dd>
        </div>
      </dl>

      {handled ? (
        <div className={styles.result}>
          <div className={styles.resultHead}>
            <Badge tone={REPORT_RESULT_TONE[handled.result]}>
              {REPORT_RESULT_LABEL[handled.result]}
            </Badge>
            <p className={styles.resultMeta}>
              {handled.handledAt} · {handled.operator}
            </p>
          </div>
          <p className={styles.resultText}>{getHandledDescription(handled)}</p>
        </div>
      ) : (
        <>
          <InfoBox variant="gray">{getNextSanctionNotice(report.nextSanctionLevel)}</InfoBox>

          <div className={styles.actions}>
            <Button
              tone="danger"
              size="lg"
              disabled={isPending}
              onClick={() => onChoose("VIOLATION")}
            >
              위반으로 처리하기
            </Button>

            <div className={styles.secondary}>
              <TextButton tone="neutral" disabled={isPending} onClick={() => onChoose("NO_ISSUE")}>
                문제 없음으로 처리하기
              </TextButton>
              <TextButton tone="danger" disabled={isPending} onClick={() => onChoose("DELETED")}>
                글 삭제하기
              </TextButton>
            </div>
          </div>
        </>
      )}
    </AdminCard>
  );
}

type ActionConfirmProps = {
  action: ReportAction;
  nextLevel: SanctionLevel | null;
  isPending: boolean;
  onClose: () => void;
  onConfirm: () => void;
};

/** 처리 확인창. 위험한 처리(위반·삭제)는 빨강, 문제 없음은 파랑 */
function ActionConfirm({ action, nextLevel, isPending, onClose, onConfirm }: ActionConfirmProps) {
  const copy = getActionCopy(action, nextLevel);

  return (
    <ConfirmModal
      isOpen
      isFullScreen
      onClose={onClose}
      onConfirm={onConfirm}
      title={copy.title}
      message={copy.message}
      confirmLabel={copy.confirmLabel}
      tone={copy.tone}
      isPending={isPending}
    />
  );
}

/** 불러오는 중(피그마 없음): 카드 두 줄 자리 */
function DetailSkeleton() {
  return (
    <div className={styles.body} aria-busy="true" aria-label="신고 상세 불러오는 중">
      <div className={styles.skeletonCard} />
      <div className={styles.side}>
        <div className={styles.skeletonCard} />
        <div className={styles.skeletonCard} />
      </div>
    </div>
  );
}
