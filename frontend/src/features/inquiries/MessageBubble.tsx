import type { InquiryMessage } from './inquiryTypes';

function formatDateTime(value: string): string {
  return new Intl.DateTimeFormat('en', { dateStyle: 'medium', timeStyle: 'short' }).format(new Date(value));
}

export interface MessageBubbleProps {
  message: InquiryMessage;
  own: boolean;
}

export function MessageBubble({ message, own }: MessageBubbleProps) {
  return (
    <li className={`flex ${own ? 'justify-end' : 'justify-start'}`}>
      <article
        className={`max-w-[85%] min-w-0 rounded-md border p-3 ${
          own ? 'border-primary bg-surface-muted' : 'border-border bg-surface'
        }`}
      >
        <div className="flex flex-wrap items-baseline justify-between gap-2 text-sm">
          <p className="font-semibold">{message.senderDisplayName}</p>
          <time dateTime={message.createdAt} className="text-text-muted">
            {formatDateTime(message.createdAt)}
          </time>
        </div>
        <p className="mt-1 whitespace-pre-wrap break-words text-text">{message.body}</p>
      </article>
    </li>
  );
}
