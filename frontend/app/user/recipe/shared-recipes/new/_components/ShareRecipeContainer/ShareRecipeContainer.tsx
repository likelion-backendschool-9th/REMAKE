"use client";

import { useId } from "react";
import Image from "next/image";

import { AddIcon } from "@solar-icons/react/linear";

import { BottomBar } from "@/components/BottomBar/BottomBar";
import { Button } from "@/components/Button/Button";
import { EmptyState } from "@/components/EmptyState/EmptyState";
import { SmallButton } from "@/components/SmallButton/SmallButton";
import { Spinner } from "@/components/Spinner/Spinner";
import { SubHeader } from "@/components/SubHeader/SubHeader";
import { TextField } from "@/components/TextField/TextField";
import { Toast } from "@/components/Toast/Toast";
import { getErrorMessageByCode } from "@/lib/error-messages";

import { RecipeBody } from "../../../../_components/RecipeBody/RecipeBody";
import {
  type ShareRecipeContainerOptions,
  TITLE_MAX_LENGTH,
  useShareRecipeContainer,
} from "./hook";

import styles from "./shareRecipeContainer.module.css";

/**
 * p4.1.1.1 레시피 공유 작성. 사진 1장(필수, 누르면 고르기·바꾸기), 레시피 제목(필수, 100자), 레시피 내용(읽기 전용, 읽어 주기 없음),
 * "레시피 공유하기"(사진과 제목이 있어야 켜짐, 확인 모달 없음). 같은 레시피는 한 주에 한 번(domain-rules 7).
 * 상태: 기본 / 인풋 포커스 / 사진 수정(사진 고른 뒤) / 완료(사진·제목 다 있음).
 */
export function ShareRecipeContainer(props: ShareRecipeContainerOptions) {
  const {
    loadError,
    recipe,
    canPublish,
    photoUrl,
    isProcessingPhoto,
    handlePhotoChange,
    titleId,
    register,
    titleError,
    canShare,
    share,
    isPending,
    toast,
  } = useShareRecipeContainer(props);
  const photoInputId = useId();
  return (
    <>
      <SubHeader title="레시피 공유하기" backHref="/user/recipe/saved-recipes" />
      <main
        className={styles.main}
        aria-busy={isPending || isProcessingPhoto || (!recipe && !loadError) || undefined}
      >
        {loadError ? (
          <EmptyState>
            <span role="alert">{loadError.message}</span>
            <br />
            {loadError.retry && (
              <SmallButton onClick={loadError.retry} disabled={loadError.isRetrying}>
                다시 시도
              </SmallButton>
            )}
          </EmptyState>
        ) : (
          <>
            {recipe && !canPublish && (
              <EmptyState>{getErrorMessageByCode("ALREADY_SHARED")}</EmptyState>
            )}

            {/* 사진 칸 전체가 파일 고르기. 사진이 있으면 "탭해서 이미지 수정" */}
            <input
              id={photoInputId}
              type="file"
              accept="image/jpeg,image/png,image/webp,image/heic,image/heif,.heic,.heif"
              disabled={isPending || isProcessingPhoto || !recipe || !canPublish}
              className={styles.srOnly}
              onChange={(event) => {
                void handlePhotoChange(event.target.files?.[0]);
                event.target.value = "";
              }}
            />
            <label
              htmlFor={photoInputId}
              className={styles.photo}
              data-empty={!photoUrl || undefined}
            >
              {isProcessingPhoto ? (
                <span className={styles.photoProcessing} role="status">
                  <Spinner label={null} />
                  사진을 처리하고 있어요
                </span>
              ) : photoUrl ? (
                <>
                  <Image
                    src={photoUrl}
                    alt="고른 레시피 사진"
                    fill
                    sizes="(max-width: 480px) 100vw, 480px"
                    unoptimized
                    className={styles.image}
                  />
                  <span className={styles.photoEdit}>탭해서 이미지 수정</span>
                </>
              ) : (
                <span className={styles.photoAdd}>
                  <Image
                    src="/images/recipe/photo-frame.svg"
                    alt=""
                    width={240}
                    height={48}
                    className={styles.photoFrame}
                  />
                  <AddIcon className={styles.photoAddIcon} aria-hidden="true" />
                  탭해서 이미지를 추가해 주세요
                </span>
              )}
            </label>

            <div className={styles.titleField}>
              <label htmlFor={titleId} className={styles.titleLabel}>
                레시피 제목
                <span className={styles.required} aria-hidden="true">
                  *
                </span>
                <span className={styles.srOnly}>(필수)</span>
              </label>
              <TextField
                id={titleId}
                placeholder="레시피 제목을 작성해 주세요"
                maxLength={TITLE_MAX_LENGTH}
                {...register("title")}
                disabled={isPending || isProcessingPhoto || !recipe || !canPublish}
                errorMessage={titleError}
                required
                clearLabel="레시피 제목 지우기"
              />
            </div>

            <RecipeBody recipe={recipe} />
          </>
        )}
      </main>

      <BottomBar className={styles.bottom}>
        <Button disabled={!canShare} onClick={share}>
          레시피 공유하기
        </Button>
      </BottomBar>
      <div className={styles.toastArea} role="status" aria-live="polite">
        {toast.value && (
          <Toast variant="error" isLeaving={toast.isLeaving} onLeft={toast.remove}>
            {toast.value}
          </Toast>
        )}
      </div>
    </>
  );
}
