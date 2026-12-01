"use client";

import { useReceiptItemRoute } from "../../../../_components/ReceiptItemRoute/ReceiptItemRoute";
import { ReceiptItemAddContainer } from "./ReceiptItemAddContainer";

export function ConnectedReceiptItemAdd() {
  const result = useReceiptItemRoute();
  return <ReceiptItemAddContainer live isLoading={!result} />;
}
