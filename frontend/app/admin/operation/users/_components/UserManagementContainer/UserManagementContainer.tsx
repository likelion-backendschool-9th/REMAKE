"use client";

import { type ReactNode, useRef, useState } from "react";

import { Badge } from "@/components/Badge/Badge";
import { Chip } from "@/components/Chip/Chip";
import { EmptyState } from "@/components/EmptyState/EmptyState";
import { InfoBox } from "@/components/InfoBox/InfoBox";
import { OverlayScroll } from "@/components/OverlayScroll/OverlayScroll";
import { SearchField } from "@/components/SearchField/SearchField";
import { Skeleton } from "@/components/Skeleton/Skeleton";
import { TextButton } from "@/components/TextButton/TextButton";
import { Toast } from "@/components/Toast/Toast";
import { useTimedToast } from "@/hooks/useTimedToast";
import { getErrorMessage } from "@/lib/error-messages";
import { formatFullDate, formatMonthDay } from "@/lib/format";

import { AdminCard } from "../../../../_components/AdminCard/AdminCard";
import { AdminLoadError } from "../../../../_components/AdminLoadError/AdminLoadError";
import { AdminPageHeader } from "../../../../_components/AdminPageHeader/AdminPageHeader";
import { useUserListQueryState } from "../../_hooks/useUserListQueryState";
import type { QuotaAdjustment } from "../../_lib/queries";
import { type AdminUser, PROVIDER_LABELS, sanctionLabel, type UserFilter } from "../../_lib/users";
import { QuotaAdjustmentModal } from "../QuotaAdjustmentModal/QuotaAdjustmentModal";

import styles from "./UserManagementContainer.module.css";

type ToastMessage = { text: string; variant: "success" | "error" };

type Props = {
  users?: AdminUser[];
  /** 서버가 필터·검색을 적용한 목록이면 true. 화면에서 한 번 더 거르지 않는다 */
  isServerFiltered?: boolean;
  /** 선택한 회원 번호. 없으면 컨테이너가 고른다(미리보기) */
  selectedId?: number;
  onSelectUser?: (userId: number) => void;
  /** 생성 횟수 조정 요청. 실패하면 throw한다. 없으면 미리보기처럼 화면 값만 바꾼다 */
  onAdjust?: (userId: number, adjustment: QuotaAdjustment) => Promise<unknown>;
  /** 목록 끝(무한 스크롤 등). 표 아래에 둔다 */
  footer?: ReactNode;
  /** 선택한 회원의 상세를 받지 못했을 때 */
  detailError?: boolean;
  initialSelectedId?: number;
  initialFilter?: UserFilter;
  initialSearch?: string;
  initialModal?: "adjust" | "reason-empty";
  initialReason?: string;
  initialToast?: string;
  hasError?: boolean;
  /** 첫 목록 요청이 실패했을 때 다시 시도하는 함수 */
  onRetry?: () => void;
};

/** a5: 실제 라우트는 데이터 연결 전 로딩. 샘플과 로컬 조정은 개발 미리보기에서만 사용한다. */
export function UserManagementContainer({
  users,
  isServerFiltered = false,
  selectedId: selectedIdProp,
  onSelectUser,
  onAdjust,
  footer,
  detailError = false,
  initialSelectedId,
  initialFilter = "ALL",
  initialSearch = "",
  initialModal,
  initialReason = "",
  initialToast,
  hasError = false,
  onRetry,
}: Props) {
  const { filter, userId, setFilter, setUserId } = useUserListQueryState({
    filter: initialFilter,
    search: initialSearch,
  });
  const [internalSelectedId, setInternalSelectedId] = useState(initialSelectedId);
  const [isModalOpen, setIsModalOpen] = useState(Boolean(initialModal));
  const [rewardOverrides, setRewardOverrides] = useState<Record<number, number>>({});
  const toast = useTimedToast<ToastMessage>(
    initialToast ? { text: initialToast, variant: "success" } : null,
  );
  const adjustingRef = useRef(false);
  const selectedId = selectedIdProp ?? internalSelectedId;
  const searchedId = userId.trim().replace(/^#/, "");
  const visibleUsers = isServerFiltered
    ? users
    : users?.filter(
        (user) =>
          (filter === "ALL" || (Boolean(user.currentSanction) && !user.deletedAt)) &&
          (!userId.trim() || String(user.userId) === searchedId),
      );
  const selected = visibleUsers?.find((user) => user.userId === selectedId) ?? visibleUsers?.[0];
  const quota = selected?.quota;
  const canAdjust = Boolean(selected && !selected.deletedAt && quota && !quota.blocked);
  const remaining = selected
    ? (rewardOverrides[selected.userId] ?? quota?.rewardRemaining ?? 0)
    : 0;

  const selectUser = (id: number) => {
    setInternalSelectedId(id);
    onSelectUser?.(id);
    setIsModalOpen(false);
  };

  const handleConfirm = async (adjustment: QuotaAdjustment) => {
    if (!selected) return;
    const { delta } = adjustment;
    const text = `생성 횟수를 ${Math.abs(delta)}회 ${delta > 0 ? "늘렸어요" : "줄였어요"}`;

    if (!onAdjust) {
      // 미리보기에서만 표시 값을 바꾼다
      setRewardOverrides((values) => ({ ...values, [selected.userId]: remaining + delta }));
      setIsModalOpen(false);
      toast.show({ text, variant: "success" });
      return;
    }

    // 같은 제출이 두 번 들어와도 한 번만 보낸다
    if (adjustingRef.current) return;
    adjustingRef.current = true;
    setIsModalOpen(false);
    try {
      await onAdjust(selected.userId, adjustment);
      toast.show({ text, variant: "success" });
    } catch (error) {
      toast.show({ text: getErrorMessage(error), variant: "error" });
    } finally {
      adjustingRef.current = false;
    }
  };

  return (
    <>
      <AdminPageHeader
        title="사용자 관리"
        description="이메일 같은 개인 정보는 보이지 않아요. 회원 번호로 찾아요."
        actions={
          <div className={styles.filters}>
            <div className={styles.chips} role="group" aria-label="사용자 필터">
              <Chip isSelected={filter === "ALL"} onClick={() => setFilter("ALL")}>
                전체
              </Chip>
              <Chip isSelected={filter === "SANCTIONED"} onClick={() => setFilter("SANCTIONED")}>
                제재 중
              </Chip>
            </div>
            <SearchField
              className={styles.search}
              aria-label="회원 번호 검색"
              placeholder="회원 번호 (예: 10087)"
              inputMode="numeric"
              value={userId}
              onChange={(event) => setUserId(event.target.value)}
            />
          </div>
        }
      />
      {hasError ? (
        <AdminLoadError title="사용자를 불러오지 못했어요" onRetry={onRetry} />
      ) : !visibleUsers ? (
        <div aria-busy="true" aria-label="사용자 목록 불러오는 중">
          <Skeleton width="100%" height="27.5rem" />
        </div>
      ) : (
        <div className={styles.content}>
          <AdminCard className={styles.list} aria-label="사용자 목록">
            <OverlayScroll axis="x" className={styles.tableScroll}>
              <table className={styles.table}>
                <caption className={styles.srOnly}>
                  회원 목록. 회원 번호를 선택하면 상세 정보를 확인합니다.
                </caption>
                <colgroup>
                  <col />
                  <col />
                  <col />
                  <col />
                  <col />
                  <col />
                </colgroup>
                <thead>
                  <tr>
                    {["회원 번호", "로그인", "가입일", "구독", "확정 위반", "제재 상태"].map(
                      (label) => (
                        <th scope="col" key={label}>
                          {label}
                        </th>
                      ),
                    )}
                  </tr>
                </thead>
                <tbody>
                  {visibleUsers.map((user) => (
                    <tr key={user.userId} data-selected={selected?.userId === user.userId}>
                      <td>
                        <button
                          className={styles.member}
                          type="button"
                          aria-pressed={selected?.userId === user.userId}
                          aria-controls="admin-user-detail"
                          onClick={() => selectUser(user.userId)}
                        >
                          #{user.userId}
                        </button>
                      </td>
                      <td>
                        <Badge>{PROVIDER_LABELS[user.provider]}</Badge>
                      </td>
                      <td>{formatMonthDay(user.joinedAt)}</td>
                      <td>
                        {user.plan === "PREMIUM" ? <Badge tone="primary">프리미엄</Badge> : "무료"}
                      </td>
                      <td>{user.violationCount}회</td>
                      <td>
                        <div className={styles.sanction}>
                          {user.deletedAt ? (
                            <>
                              <Badge>탈퇴</Badge>
                              <span>{formatMonthDay(user.deletedAt)} 탈퇴</span>
                            </>
                          ) : user.currentSanction ? (
                            <>
                              <Badge
                                tone={
                                  user.currentSanction.type === "SHARING" ? "warning" : "danger"
                                }
                              >
                                {sanctionLabel(user.currentSanction.type)}
                              </Badge>
                              {user.currentSanction.endsAt && (
                                <span>{formatMonthDay(user.currentSanction.endsAt)}까지</span>
                              )}
                            </>
                          ) : (
                            "-"
                          )}
                        </div>
                      </td>
                    </tr>
                  ))}
                  {visibleUsers.length === 0 && (
                    <tr>
                      <td className={styles.empty} colSpan={6}>
                        <EmptyState>
                          {userId.trim()
                            ? /^\d+$/.test(searchedId)
                              ? `회원 #${searchedId}를 찾지 못했어요`
                              : "회원 번호를 숫자로 입력해 주세요 (예: 10087)"
                            : "조건에 맞는 사용자가 없어요"}
                        </EmptyState>
                      </td>
                    </tr>
                  )}
                </tbody>
              </table>
            </OverlayScroll>
            {footer}
          </AdminCard>
          {selected && (
            <AdminCard
              className={styles.detail}
              id="admin-user-detail"
              aria-label={`회원 #${selected.userId} 상세`}
            >
              <h2>회원 #{selected.userId}</h2>
              <dl className={styles.facts}>
                <div>
                  <dt>로그인</dt>
                  <dd>{selected.deletedAt ? "-" : PROVIDER_LABELS[selected.provider]}</dd>
                </div>
                <div>
                  <dt>가입일</dt>
                  <dd>{formatFullDate(selected.joinedAt)}</dd>
                </div>
                <div>
                  <dt>구독</dt>
                  <dd>
                    {selected.deletedAt ? "-" : selected.plan === "PREMIUM" ? "프리미엄" : "무료"}
                  </dd>
                </div>
                <div>
                  <dt>확정 위반</dt>
                  <dd>{selected.violationCount}회</dd>
                </div>
                <div>
                  <dt>남은 생성 횟수</dt>
                  <dd>
                    {selected.deletedAt
                      ? "-"
                      : !quota
                        ? detailError
                          ? "불러오지 못했어요"
                          : "불러오는 중"
                        : quota.blocked
                          ? "계정 정지로 사용 못 함"
                          : `오늘 ${quota.todayRemaining}회 · 보상 ${remaining}회`}
                  </dd>
                </div>
              </dl>
              {canAdjust && (
                <TextButton
                  className={styles.adjust}
                  withArrow
                  onClick={() => setIsModalOpen(true)}
                >
                  생성 횟수 조정
                </TextButton>
              )}
              <dl className={styles.facts}>
                <div>
                  <dt>현재 제재</dt>
                  <dd
                    data-danger={
                      selected.currentSanction?.type !== "SHARING" &&
                      Boolean(selected.currentSanction)
                    }
                  >
                    {selected.deletedAt
                      ? `탈퇴(${formatMonthDay(selected.deletedAt)})`
                      : selected.currentSanction
                        ? `${sanctionLabel(selected.currentSanction.type, true)}${selected.currentSanction.endsAt ? ` · ${formatMonthDay(selected.currentSanction.endsAt)}까지` : ""}`
                        : "없음"}
                  </dd>
                </div>
              </dl>
              <h3>제재 이력</h3>
              {selected.sanctions === undefined ? (
                <p className={styles.muted}>
                  {detailError ? "제재 이력을 불러오지 못했어요" : "불러오는 중"}
                </p>
              ) : selected.sanctions.length ? (
                <ul className={styles.history}>
                  {selected.sanctions.map((sanction) => (
                    <li key={sanction.level}>
                      <p>
                        {formatMonthDay(sanction.startsAt)}　{sanction.level}차 ·{" "}
                        {sanction.type === "PERMANENT"
                          ? ""
                          : sanction.level === 1
                            ? "7일 "
                            : "30일 "}
                        {sanctionLabel(sanction.type, true)}
                      </p>
                      <small>신고된 글 &quot;{sanction.sharedRecipeTitle}&quot;</small>
                    </li>
                  ))}
                </ul>
              ) : (
                <p className={styles.muted}>제재 이력이 없어요</p>
              )}
              <InfoBox>
                {selected.deletedAt
                  ? "탈퇴하면 회원 번호만 남아요. 지우지 않은 공유 글은 익명 게시물로 남아요."
                  : "제재 단계: 1차 7일 공유 정지 · 2차 30일 공유 정지 · 3차 30일 계정 정지 · 4차 계정 정지(영구)"}
              </InfoBox>
            </AdminCard>
          )}
        </div>
      )}
      {isModalOpen && selected && canAdjust && (
        <QuotaAdjustmentModal
          key={selected.userId}
          userId={selected.userId}
          remaining={remaining}
          initialReason={initialReason}
          initialError={initialModal === "reason-empty"}
          onClose={() => setIsModalOpen(false)}
          onConfirm={handleConfirm}
        />
      )}
      <div className={styles.toast} aria-live="polite" aria-atomic="true">
        {toast.value && (
          <Toast variant={toast.value.variant} isLeaving={toast.isLeaving} onLeft={toast.remove}>
            {toast.value.text}
          </Toast>
        )}
      </div>
    </>
  );
}
