"use client";

import { useRouter } from "next/navigation";

import { zodResolver } from "@hookform/resolvers/zod";
import { useForm, useWatch } from "react-hook-form";

import { Button } from "@/components/Button/Button";
import { Toast } from "@/components/Toast/Toast";
import { useTimedToast } from "@/hooks/useTimedToast";
import { getErrorMessage } from "@/lib/error-messages";
import { track, trackErrorShown } from "@/lib/events";
import { SETTINGS_HREF } from "@/lib/navigation";
import { useProfileQuery, useUpdateProfileMutation } from "@/lib/queries/profile";

import { HouseholdSizeField } from "../../../../_components/HouseholdSizeField/HouseholdSizeField";
import { QuestionLayout } from "../../../../_components/QuestionLayout/QuestionLayout";
import { getHouseholdError, type HouseholdForm, householdSchema } from "../../../../_lib/household";

import styles from "./SettingHouseholdContainer.module.css";

const FORM_ID = "setting-household-form";

type SettingHouseholdContainerProps = {
  /** 처음 입력값. 미리보기용. live이고 비우면 서버 프로필 값으로 채운다 */
  defaultHouseholdSize?: string;
  /** 실제 화면. API 5·6을 붙인다. 미리보기(/dev)는 끈다 */
  live?: boolean;
};

/**
 * p1.3.1 가구원 설정. 숫자 1~50을 넣으면 버튼이 "가구원 N명 저장"으로 바뀌고 활성이 된다(입력 전은 비활성 "저장").
 * 상태: 입력 전(p1.3.1-가구원 설정) / 입력됨 / 범위 밖 오류.
 */
export function SettingHouseholdContainer({
  defaultHouseholdSize = "",
  live = false,
}: SettingHouseholdContainerProps) {
  const router = useRouter();
  const profileQuery = useProfileQuery({ enabled: live && !defaultHouseholdSize });
  const updateProfile = useUpdateProfileMutation();
  const toast = useTimedToast<string>();
  const initialSize =
    defaultHouseholdSize ||
    (live && profileQuery.data?.householdSize != null
      ? String(profileQuery.data.householdSize)
      : "");
  const { register, handleSubmit, control } = useForm<HouseholdForm>({
    resolver: zodResolver(householdSchema),
    // 서버 값이 나중에 오면 폼 키를 바꿔 다시 마운트한다
    values: { householdSize: initialSize },
  });
  const value = useWatch({ control, name: "householdSize" });
  const isValid = Boolean(value) && !getHouseholdError(value);

  const onSubmit = ({ householdSize }: HouseholdForm) => {
    if (!live) return;
    const next = Number(householdSize);
    track("setting_changed", { setting_key: "household_size" });
    updateProfile.mutate(
      { householdSize: next },
      {
        onSuccess: () => router.push(SETTINGS_HREF),
        onError: (error) => {
          trackErrorShown(error);
          toast.show(getErrorMessage(error));
        },
      },
    );
  };

  return (
    <QuestionLayout
      title="가구원 설정을 해주세요!"
      footer={
        <Button
          type="submit"
          form={FORM_ID}
          disabled={!isValid || updateProfile.isPending}
          isLoading={updateProfile.isPending}
        >
          {/* 값이 맞을 때만 "가구원 N명 저장", 입력 전·범위 밖은 "저장"(피그마는 입력 전에도 "가구원 N명 저장") */}
          {isValid ? `가구원 ${Number(value)}명 저장` : "저장"}
        </Button>
      }
    >
      <form id={FORM_ID} className={styles.form} onSubmit={handleSubmit(onSubmit)} noValidate>
        <HouseholdSizeField
          field={register("householdSize")}
          value={value}
          placeholder="숫자만 작성 가능합니다."
        />
      </form>
      <div className={styles.toastArea} role="status" aria-live="polite">
        {toast.value && (
          <Toast variant="error" isLeaving={toast.isLeaving} onLeft={toast.remove}>
            {toast.value}
          </Toast>
        )}
      </div>
    </QuestionLayout>
  );
}
