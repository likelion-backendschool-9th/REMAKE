"use client";

import { useId } from "react";
import Image from "next/image";

import { AddIcon } from "@solar-icons/react/linear";

import { BottomBar } from "@/components/BottomBar/BottomBar";
import { Button } from "@/components/Button/Button";
import { EmptyState } from "@/components/EmptyState/EmptyState";
import { Skeleton } from "@/components/Skeleton/Skeleton";
import { SmallButton } from "@/components/SmallButton/SmallButton";
import { Spinner } from "@/components/Spinner/Spinner";
import { SubHeader } from "@/components/SubHeader/SubHeader";
import { TextField } from "@/components/TextField/TextField";
import { Toast } from "@/components/Toast/Toast";

import { RecipeBody } from "../../../../../_components/RecipeBody/RecipeBody";
import {
  type EditSharedRecipeContainerOptions,
  type EditSharedRecipeFormOptions,
  TITLE_MAX_LENGTH,
  useEditSharedRecipeContainer,
  useEditSharedRecipeForm,
} from "./hook";

import styles from "./editSharedRecipeContainer.module.css";

/**
 * p4.1.4.2.1 내 공유 레시피 수정. 헤더 "레시피 수정하기"(피그마 6078:5140, #328), 사진(탭해서 바꾸기), 레시피 제목(필수),
 * 레시피 내용(읽기 전용), 아래 "수정하기"(사진과 제목이 있어야 켜짐).
 * 수정 권한이 있는 작성자만 연다(canEdit). 제목·사진만 고치고 재료·단계는 그대로다.
 * 새 사진은 공유 작성과 같은 전처리(processSharedPhoto: HEIC 변환, 축소·압축 뒤 JPEG·PNG·WebP 5MiB 이하)를 거친다.
 */
export function EditSharedRecipeContainer(props: EditSharedRecipeContainerOptions) {
  const { loadError, handleBack, loaded, handleSubmit, isSubmitting } =
    useEditSharedRecipeContainer(props);
  if (loadError) {
    return (
      <>
        <SubHeader title="레시피 수정하기" onBack={handleBack} />
        <main className={styles.main}>
          <EmptyState>
            <span role="alert">{loadError.message}</span>
            {loadError.retry && (
              <SmallButton onClick={loadError.retry} disabled={loadError.isRetrying}>
                다시 시도
              </SmallButton>
            )}
          </EmptyState>
        </main>
      </>
    );
  }

  return (
    <EditSharedRecipeForm
      recipe={props.recipe}
      initialPhotoUrl={props.initialPhotoUrl}
      initialTitle={props.initialTitle}
      initialTitleFocused={props.initialTitleFocused}
      loaded={loaded}
      onSubmit={handleSubmit}
      onBack={handleBack}
      isSubmitting={isSubmitting}
    />
  );
}

function EditSharedRecipeForm({
  onBack,
  ...options
}: EditSharedRecipeFormOptions & { onBack?: () => void }) {
  const {
    recipe,
    photoUrl,
    isProcessingPhoto,
    handlePhotoChange,
    titleId,
    register,
    titleError,
    canSubmit,
    submit,
    isSubmitting,
    toast,
  } = useEditSharedRecipeForm(options);
  const photoInputId = useId();
  return (
    <>
      <SubHeader title="레시피 수정하기" onBack={onBack} />
      <main
        className={styles.main}
        aria-busy={!recipe || isProcessingPhoto || isSubmitting || undefined}
      >
        <>
          <input
            id={photoInputId}
            type="file"
            accept="image/jpeg,image/png,image/webp,image/heic,image/heif,.heic,.heif"
            disabled={!recipe || isProcessingPhoto || isSubmitting}
            className={styles.srOnly}
            onChange={(event) => {
              void handlePhotoChange(event.target.files?.[0]);
              event.target.value = "";
            }}
          />
          {recipe ? (
            <label htmlFor={photoInputId} className={styles.photo}>
              {isProcessingPhoto ? (
                <span className={styles.photoProcessing} role="status">
                  <Spinner label={null} />
                  사진을 처리하고 있어요
                </span>
              ) : photoUrl ? (
                <>
                  <Image
                    src={photoUrl}
                    alt="공유 레시피 사진"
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
          ) : (
            <div className={styles.photo} data-loading>
              <Skeleton width="100%" height="100%" radius="0" />
            </div>
          )}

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
              disabled={!recipe}
              errorMessage={titleError}
              required
              clearLabel="레시피 제목 지우기"
            />
          </div>

          <RecipeBody recipe={recipe} />
        </>
      </main>

      <BottomBar className={styles.bottom}>
        <Button disabled={!canSubmit} onClick={submit}>
          {isSubmitting ? "수정 중…" : "수정하기"}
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
