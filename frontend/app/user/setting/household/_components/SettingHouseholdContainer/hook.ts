import { useRouter } from "next/navigation";

import { zodResolver } from "@hookform/resolvers/zod";
import { useForm, useWatch } from "react-hook-form";

import { useUpdateProfileMutation } from "@/hooks/profile";
import { useResetOnHide } from "@/hooks/useResetOnHide";
import { getErrorMessage } from "@/lib/error-messages";
import { track, trackErrorShown } from "@/lib/events";
import { showFlashToast } from "@/lib/flash-toast";
import { replaceBack } from "@/lib/nav-transition";
import { SETTINGS_HREF } from "@/lib/navigation";

import { getHouseholdError, type HouseholdForm, householdSchema } from "../../../../_lib/household";

const HOUSEHOLD_PATH = "/user/setting/household";

export type SettingHouseholdContainerOptions = {
  /** 처음 입력값. 미리보기용, 기본 빈칸(피그마 p1.3.1) */
  defaultHouseholdSize?: string;
  /** 실제 화면. API 6으로 저장한다. 미리보기(/dev)는 끈다 */
  live?: boolean;
};

/**
 * 가구원 수 입력 폼과 저장(API 6 { householdSize }, 성공하면 E14 setting_changed 후 설정으로 돌아감).
 * 떠난 화면은 숨겨진 채 남으므로(cacheComponents의 Activity), 저장에 성공했으면 숨겨질 때 저장 상태와 입력을 처음으로 되돌린다.
 * 그러지 않으면 다시 들어왔을 때 성공 상태가 남아 버튼이 로딩으로 굳는다(#710).
 */
export function useSettingHouseholdContainer({
  defaultHouseholdSize = "",
  live = false,
}: SettingHouseholdContainerOptions) {
  const router = useRouter();
  const updateProfile = useUpdateProfileMutation();
  const {
    register,
    handleSubmit,
    control,
    reset: resetForm,
  } = useForm<HouseholdForm>({
    resolver: zodResolver(householdSchema),
    defaultValues: { householdSize: defaultHouseholdSize },
  });
  const resetAfterLeave = useResetOnHide(() => {
    updateProfile.reset();
    resetForm({ householdSize: defaultHouseholdSize });
  });
  const value = useWatch({ control, name: "householdSize" });
  const isValid = Boolean(value) && !getHouseholdError(value);

  const onSubmit = ({ householdSize }: HouseholdForm) => {
    if (!live) return;
    updateProfile.mutate(
      { householdSize: Number(householdSize) },
      {
        onSuccess: () => {
          track("setting_changed", { setting_key: "household_size" });
          resetAfterLeave();
          replaceBack(router, SETTINGS_HREF);
        },
        onError: (error) => {
          trackErrorShown(error);
          showFlashToast(getErrorMessage(error), "error", HOUSEHOLD_PATH);
        },
      },
    );
  };

  return {
    field: register("householdSize"),
    value,
    isValid,
    submit: handleSubmit(onSubmit),
    /** 성공 뒤 설정으로 옮겨 갈 때까지 다시 누르지 못하게 한다 */
    isSaving: updateProfile.isPending || updateProfile.isSuccess,
  };
}
