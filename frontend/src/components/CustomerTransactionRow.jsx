import {
  ArrowDownLeft,
  ArrowLeftRight,
  ArrowUpRight,
  History,
} from "lucide-react";

function CustomerTransactionRow({ transaction, customerAccountNumbers }) {
  const type = transaction.transactionType;
  const sourceAccount = transaction.fromAccountNumber;
  const destinationAccount = transaction.toAccountNumber;
  const isSender = customerAccountNumbers.has(sourceAccount);
  const isReceiver = customerAccountNumbers.has(destinationAccount);
  const isOwnAccountTransfer = type === "TRANSFER"
    && isSender
    && isReceiver
    && sourceAccount !== destinationAccount;

  let icon = <History size={20} />;
  let description = "Transaction";
  let direction = "";

  if (type === "DEPOSIT") {
    icon = <ArrowDownLeft size={20} />;
    description = `Deposit into account ${destinationAccount || ""}`.trim();
    direction = "credit";
  } else if (type === "WITHDRAWAL") {
    icon = <ArrowUpRight size={20} />;
    description = `Withdrawal from account ${sourceAccount || ""}`.trim();
    direction = "debit";
  } else if (type === "TRANSFER") {
    icon = <ArrowLeftRight size={20} />;
    direction = isSender || !isReceiver ? "debit" : "credit";
    description = isOwnAccountTransfer
      ? "Transfer between your accounts"
      : direction === "debit"
        ? `Transfer to account ${destinationAccount || ""}`.trim()
        : `Transfer from account ${sourceAccount || ""}`.trim();
  }

  const numericAmount = Number(transaction.amount);
  const amount = Number.isFinite(numericAmount)
    ? numericAmount.toLocaleString("en-IN", {
      minimumFractionDigits: 2,
      maximumFractionDigits: 2,
    })
    : String(transaction.amount ?? "");
  const occurredAt = transaction.createdAt
    ? new Date(transaction.createdAt)
    : null;
  const dateLabel = occurredAt && !Number.isNaN(occurredAt.getTime())
    ? occurredAt.toLocaleString()
    : "Date not available";
  const status = transaction.status || "UNKNOWN";
  const sign = direction === "credit" ? "+" : direction === "debit" ? "−" : "";
  const amountDisplay = isOwnAccountTransfer
    ? (
      <div className="customer-transaction-amounts">
        <div className="customer-transaction-amount-leg debit">
          <strong className="customer-transaction-amount debit">
            −₹{amount}
          </strong>
          <span>From {sourceAccount}</span>
        </div>
        <div className="customer-transaction-amount-leg credit">
          <strong className="customer-transaction-amount credit">
            +₹{amount}
          </strong>
          <span>To {destinationAccount}</span>
        </div>
      </div>
    )
    : (
      <strong className={`customer-transaction-amount ${direction}`}>
        {sign}₹{amount}
      </strong>
    );

  return (
    <div className="customer-transaction-row">
      <div className="customer-transaction-icon">{icon}</div>
      <div className="customer-transaction-info">
        <strong>{type || "TRANSACTION"}</strong>
        <span>{description}</span>
        <span>Reference: {transaction.transactionReference || "Unavailable"}</span>
        {transaction.failureReason && (
          <span className="customer-transaction-reason">
            Reason: {transaction.failureReason}
          </span>
        )}
        <span>{dateLabel}</span>
      </div>
      {amountDisplay}
      <span className={`customer-transaction-status ${status.toLowerCase()}`}>
        {status}
      </span>
    </div>
  );
}

export default CustomerTransactionRow;
