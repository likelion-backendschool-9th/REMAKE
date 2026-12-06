// 이 기기에서 온보딩을 마친 계정이 로그인한 적이 있는지(localStorage). 로그아웃해도 남긴다.
// 소셜 인증에서 돌아오는 화면이 로그인 API(API 1)를 기다리는 동안 무엇을 보일지 정하는 데만 쓴다:
// 남아 있으면 곧 냉장고로 갈 테니 냉장고 스켈레톤, 없으면(처음 로그인·새 기기·온보딩 전) 스피너.
// 온보딩 여부는 API 1 응답에야 알 수 있어 기기 기록으로 짐작한다. 틀려도 기다리는 동안의 모양만 어긋난다.
// 남기기: API 1·스플래시 프로필(API 5)이 온보딩 완료를 알려 줄 때, 온보딩을 마칠 때. 지우기: 온보딩 전 계정으로 로그인, 계정 삭제.

const ONBOARDED_LOGIN_KEY = "remake.onboardedLogin";

/** 지금 로그인한 계정의 온보딩 완료 여부를 남긴다. 저장소를 못 쓰면(사생활 보호 모드 등) 스피너만 보인다 */
export function setOnboardedLogin(onboarded: boolean) {
  try {
    if (onboarded) localStorage.setItem(ONBOARDED_LOGIN_KEY, "1");
    else localStorage.removeItem(ONBOARDED_LOGIN_KEY);
  } catch {
    // 남기지 못해도 로그인·온보딩에는 영향이 없다
  }
}

export function hasOnboardedLogin(): boolean {
  try {
    return localStorage.getItem(ONBOARDED_LOGIN_KEY) === "1";
  } catch {
    return false;
  }
}
