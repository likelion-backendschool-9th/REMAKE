import Image from "next/image";

import styles from "./DesktopQrPanel.module.css";

/**
 * 넓은 화면(PC)에서 480px 화면 영역 왼쪽 아래에 두는 "휴대폰으로 열기" 안내(피그마 추가 화면 `QR-모바일에서 열기` 6591:1042,
 * 1920×960 배치 `qr` 6594:8937). 로고 마크, 제목, 설명 세 줄, 흰 카드 안 QR, 안내 한 줄.
 * 화면 영역 옆에 자리가 있을 때(폭 1200·높이 600 이상)만 보이고, 그보다 좁으면 그리지 않는다(display: none).
 * 누를 것이 없는 안내라 클릭은 아래로 통과시킨다. 운영자 화면은 화면 전체를 덮어(position: fixed, DOM 뒤쪽) 이 안내 위에 그린다.
 */
export function DesktopQrPanel() {
  return (
    <aside className={styles.panel} aria-labelledby="desktop-qr-title">
      <div className={styles.intro}>
        <Image src="/images/logo-mark.png" alt="" width={96} height={57} />
        <div className={styles.texts}>
          <h2 id="desktop-qr-title" className={styles.title}>
            냉장고 속 재료의 재발견
          </h2>
          <p className={styles.description}>
            지금, 휴대폰으로 리메이크에서
            <br />
            냉장고 관리부터 AI 레시피 추천,
            <br />
            식단표까지 한 번에 받아 보세요!
          </p>
        </div>
      </div>
      <div className={styles.qr}>
        <div className={styles.card}>
          {/* 피그마 qr(6589:7034)을 SVG로 내보낸 파일. 가운데 리메이크 아이콘 포함 */}
          <Image
            src="/images/desktop/remake-qr.svg"
            alt="리메이크 바로가기 QR 코드"
            width={124}
            height={124}
          />
        </div>
        <p className={styles.caption}>휴대폰 카메라로 찍으면 바로 열려요</p>
      </div>
    </aside>
  );
}
