"use client";

import { type KeyboardEvent, useRef } from "react";
import { createPortal } from "react-dom";

import { AddIcon, CloseIcon, MinusIcon, RestartIcon } from "@solar-icons/react/linear";

import { IconButton } from "@/components/IconButton/IconButton";
import { useDialogLayer } from "@/hooks/useDialogLayer";
import { useIsClient } from "@/hooks/useIsClient";

import { usePanZoom, ZOOM_STEP } from "./usePanZoom";

import styles from "./ReceiptViewer.module.css";

type ReceiptViewerProps = { photoUrl: string; isOpen: boolean; onClose: () => void };

/**
 * 영수증 크게 보기(피그마 6229:5175). 처음에는 사진 전체가 화면에 한 번에 들어오게 보여 주고, 사용자가 키워서 확인한다.
 * 사진을 끌어 원하는 곳으로 옮기고(스크롤바 없음), 두 손가락·마우스 휠·아래 +/− 버튼·두 번 누르기로 확대·축소한다(#480).
 * 키보드: +/− 확대·축소, 0 처음 배율, Esc 닫기.
 */
export function ReceiptViewer({ photoUrl, isOpen, onClose }: ReceiptViewerProps) {
  const layerRef = useRef<HTMLDivElement>(null);
  const stageRef = useRef<HTMLDivElement>(null);
  const isClient = useIsClient();
  useDialogLayer(isOpen && isClient, onClose, layerRef);
  const { view, limits, measure, zoomBy, reset, handlers } = usePanZoom(stageRef);

  if (!isOpen || !isClient) return null;

  const percent = view && limits ? Math.round((view.scale / limits.initial) * 100) : 100;
  const canZoomIn = !!view && !!limits && view.scale < limits.max - 1e-6;
  const canZoomOut = !!view && !!limits && view.scale > limits.min + 1e-6;

  const onKeyDown = (event: KeyboardEvent) => {
    if (event.key === "+" || event.key === "=") zoomBy(ZOOM_STEP);
    else if (event.key === "-") zoomBy(1 / ZOOM_STEP);
    else if (event.key === "0") reset();
  };

  return createPortal(
    // data-lenis-prevent: 휠·터치를 부드러운 스크롤(lib/smooth-scroll)이 가져가지 않고 이 화면이 확대·이동에 쓴다
    <div ref={layerRef} className={styles.layer} data-lenis-prevent="">
      <div
        role="dialog"
        aria-modal="true"
        aria-label="영수증 크게 보기"
        tabIndex={-1}
        className={styles.viewer}
        onKeyDown={onKeyDown}
      >
        <div ref={stageRef} className={styles.stage} {...handlers}>
          {/* 사진 크기가 사진마다 달라 Image의 고정 크기를 쓸 수 없다. 로컬 blob 주소라 최적화할 것도 없다 */}
          {/* eslint-disable-next-line @next/next/no-img-element */}
          <img
            src={photoUrl}
            alt="고른 영수증 사진"
            draggable={false}
            className={styles.photo}
            style={
              view && limits
                ? {
                    width: `${limits.naturalWidth * view.scale}px`,
                    height: `${limits.naturalHeight * view.scale}px`,
                    transform: `translate(calc(-50% + ${view.x}px), calc(-50% + ${view.y}px))`,
                  }
                : { visibility: "hidden" }
            }
            ref={(image) => {
              // 이미 받아 둔 사진은 onLoad보다 먼저 읽혀 있을 수 있다
              if (image?.complete && image.naturalWidth > 0 && !limits) {
                measure(image.naturalWidth, image.naturalHeight);
              }
            }}
            onLoad={(event) =>
              measure(event.currentTarget.naturalWidth, event.currentTarget.naturalHeight)
            }
          />
        </div>

        <IconButton
          icon={<CloseIcon strokeWidth={1.5} />}
          label="닫기"
          onClick={onClose}
          className={styles.close}
        />

        <div className={styles.zoomBar}>
          <IconButton
            icon={<MinusIcon strokeWidth={1.5} />}
            label="축소"
            disabled={!canZoomOut}
            onClick={() => zoomBy(1 / ZOOM_STEP)}
            className={styles.zoomButton}
          />
          <button
            type="button"
            className={styles.zoomValue}
            onClick={reset}
            aria-label="처음 크기로"
          >
            {percent}%
            <RestartIcon className={styles.resetIcon} aria-hidden="true" />
          </button>
          <IconButton
            icon={<AddIcon strokeWidth={1.5} />}
            label="확대"
            disabled={!canZoomIn}
            onClick={() => zoomBy(ZOOM_STEP)}
            className={styles.zoomButton}
          />
        </div>
      </div>
    </div>,
    document.body,
  );
}
