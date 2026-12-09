"use client";

import { useRouter } from "next/navigation";

import { BottomBar } from "@/components/BottomBar/BottomBar";
import { Button } from "@/components/Button/Button";
import { ResultState } from "@/components/ResultState/ResultState";
import { SubHeader } from "@/components/SubHeader/SubHeader";
import { TextButton } from "@/components/TextButton/TextButton";
import { useScreen } from "@/hooks/useScreen";
import { isApiError } from "@/lib/api/errors";
import { getErrorMessage } from "@/lib/error-messages";
import { pushBack, pushForward } from "@/lib/nav-transition";
import { SETTINGS_HREF, SUBSCRIPTION_HREF } from "@/lib/navigation";

import { useHideQuickActionFab } from "../QuickActionFab/useHideQuickActionFab";

import styles from "./RecipeGenerationStatus.module.css";

/** 프리미엄의 하루 레시피 생성 횟수(errors.md GENERATION_LIMIT_EXCEEDED: 기본 2, 프리미엄 4) */
const PREMIUM_DAILY_RECIPES = 4;
/** 실패해도 차감하지 않는다(domain-rules 2) */
const NOT_CHARGED = "생성 횟수는 차감되지 않았어요.";

type RecipeGenerationStatusProps = {
  status: "loading" | "error";
  /** 서브 헤더 제목 */
  headerTitle?: string;
  /** status가 "error"일 때의 오류. code로 화면을 나눈다 */
  error?: unknown;
  /** 있으면 "다시 시도하기" 버튼을 보인다(횟수 소진·재료 부족에는 보이지 않음) */
  onRetry?: () => void;
  /** 있으면 재료 부족(NO_INGREDIENTS) 화면의 기본 버튼을 "재료 보충 켜고 다시 만들기"로 보인다 */
  onEnableSupplementAndRetry?: () => void;
  /** 재료 보충을 켜는 중이면 위 버튼에 로딩을 보인다 */
  isEnablingSupplement?: boolean;
  /** 뒤로 가기(서브 헤더 ←)와 돌아가기 버튼 */
  onBack: () => void;
  backLabel?: string;
  /** 프리미엄 구독 중이면(API 5 plan) 횟수 소진 화면에 구독 안내 문구와 "프리미엄 알아보기"를 두지 않는다 */
  isPremium?: boolean;
};

/**
 * 빠른 생성(p4.1·빠른 사용 버튼)·커스텀 생성(p4.1.2)·다시 받기가 함께 쓰는 생성 중·실패·횟수 소진 화면
 * (피그마 p4.1.3-레시피 생성 중 6132:5488, -생성 실패-재료 부족 6132:5458, -생성 실패-AI 오류 6132:5465,
 * -생성 횟수 소진 6132:5473). 결과 안내는 서브 헤더 아래에 두고, 버튼은 아래 고정 영역에 "돌아가기"(글자) + 큰 버튼.
 * 오류 code별 화면: GENERATION_LIMIT_EXCEEDED(횟수 소진), NO_INGREDIENTS(재료 부족),
 * AI_TIMEOUT·CLIENT_TIMEOUT(오래 걸림, 시간 초과 화면은 따로 만든다), 그 밖(AI 오류).
 */
export function RecipeGenerationStatus({
  status,
  headerTitle = "레시피 생성",
  error,
  onRetry,
  onEnableSupplementAndRetry,
  isEnablingSupplement,
  onBack,
  backLabel = "돌아가기",
  isPremium = false,
}: RecipeGenerationStatusProps) {
  // 로딩·실패·횟수 소진은 주소가 없는 화면 안 상태라 열린 동안 화면 코드를 바꾼다(screen_viewed, X-Screen)
  useScreen("recipe_loading", status === "loading");
  useScreen("recipe_generate_error", status === "error");
  // 레시피 홈·빠른 사용 버튼(상단 탭 화면)에서 주소 그대로 이 화면으로 바뀌므로, 그동안 빠른 사용 버튼을 숨긴다
  useHideQuickActionFab();

  return (
    <>
      <SubHeader title={headerTitle} onBack={onBack} className={styles.header} />
      {status === "loading" ? (
        <main className={styles.main} data-status="loading">
          <ResultState
            variant="loading"
            title="레시피를 만들고 있어요"
            description={"냉장고 재료에 맞춰 만들고 있어요.\n최대 1분 정도 걸릴 수 있어요."}
          />
        </main>
      ) : (
        <ErrorState
          error={error}
          onRetry={onRetry}
          onEnableSupplementAndRetry={onEnableSupplementAndRetry}
          isEnablingSupplement={isEnablingSupplement}
          onBack={onBack}
          backLabel={backLabel}
          isPremium={isPremium}
        />
      )}
    </>
  );
}

function ErrorState({
  error,
  onRetry,
  onEnableSupplementAndRetry,
  isEnablingSupplement,
  onBack,
  backLabel,
  isPremium,
}: Pick<
  RecipeGenerationStatusProps,
  "error" | "onRetry" | "onEnableSupplementAndRetry" | "isEnablingSupplement" | "onBack"
> & {
  backLabel: string;
  isPremium: boolean;
}) {
  const router = useRouter();
  const code = isApiError(error) ? error.code : null;

  if (code === "GENERATION_LIMIT_EXCEEDED") {
    return (
      <StatusLayout
        variant="info"
        title="오늘 레시피 생성 횟수를 다 썼어요"
        description={
          isPremium
            ? "내일 0시에 다시 생겨요."
            : `내일 0시에 다시 생겨요.\n프리미엄을 구독하면 하루 ${PREMIUM_DAILY_RECIPES}회까지 만들 수 있어요.`
        }
        onBack={onBack}
        backLabel={backLabel}
        primary={
          isPremium
            ? undefined
            : { label: "프리미엄 알아보기", onClick: () => pushForward(router, SUBSCRIPTION_HREF) }
        }
      />
    );
  }

  if (code === "NO_INGREDIENTS") {
    return (
      <StatusLayout
        variant="error"
        title="재료가 부족해 레시피를 만들지 못했어요"
        description={`설정에서 '레시피 재료 보충 여부'를 켜면\n부족한 재료를 더해 만들어 드려요.\n${NOT_CHARGED}`}
        onBack={onBack}
        backLabel={backLabel}
        primary={
          onEnableSupplementAndRetry
            ? {
                label: "재료 보충 켜고 다시 만들기",
                onClick: onEnableSupplementAndRetry,
                isLoading: isEnablingSupplement,
              }
            : { label: "설정으로 가기", onClick: () => pushBack(router, SETTINGS_HREF) }
        }
      />
    );
  }

  // 시간 초과는 따로 만들 화면 전까지 AI 오류와 같은 자리에 제목만 다르게 둔다
  const isSlow = code === "AI_TIMEOUT" || code === "CLIENT_TIMEOUT";
  return (
    <StatusLayout
      variant="error"
      title={isSlow ? "생성이 오래 걸리고 있어요" : "레시피를 만들지 못했어요"}
      description={isSlow ? getErrorMessage(error) : `잠시 후 다시 시도해 주세요.\n${NOT_CHARGED}`}
      onBack={onBack}
      backLabel={backLabel}
      primary={onRetry && { label: "다시 시도하기", onClick: onRetry }}
    />
  );
}

/**
 * 실패·횟수 소진 화면 틀: 가운데 결과 안내 + 아래 고정 영역.
 * 큰 버튼이 있으면 "돌아가기"는 그 위 글자 버튼(text/assist), 없으면 "돌아가기"가 큰 버튼이다
 */
function StatusLayout({
  variant,
  title,
  description,
  onBack,
  backLabel,
  primary,
}: {
  variant: "error" | "info";
  title: string;
  description: string;
  onBack: () => void;
  backLabel: string;
  primary?: { label: string; onClick: () => void; isLoading?: boolean };
}) {
  return (
    <>
      <main className={styles.main} data-status="error">
        <ResultState variant={variant} title={title} description={description} />
      </main>
      <BottomBar>
        {primary ? (
          <>
            <TextButton tone="neutral" onClick={onBack}>
              {backLabel}
            </TextButton>
            <Button
              className={styles.primary}
              isLoading={primary.isLoading}
              onClick={primary.onClick}
            >
              {primary.label}
            </Button>
          </>
        ) : (
          <Button onClick={onBack}>{backLabel}</Button>
        )}
      </BottomBar>
    </>
  );
}
