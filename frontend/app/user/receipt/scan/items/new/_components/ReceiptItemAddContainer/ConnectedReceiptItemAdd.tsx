"use client";

import { useReceiptItemRoute } from "../../../../_hooks/useReceiptItemRoute";
import { ReceiptItemAddContainer } from "./ReceiptItemAddContainer";

export function ConnectedReceiptItemAdd() {
  const result = useReceiptItemRoute();
  return <ReceiptItemAddContainer live isLoading={!result} />;
}
