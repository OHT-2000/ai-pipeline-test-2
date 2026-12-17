import { useRef, useState } from 'react';
import { Upload } from 'lucide-react';
import { Alert } from '../../components/ui/Alert';
import { Button } from '../../components/ui/Button';
import { authStore } from '../../lib/authStore';
import { isApiError } from '../../lib/errors';
import { bannersApi } from './bannersApi';

export interface BannerImageUploaderProps {
  mediaId: string;
  onUploaded: (mediaId: string, previewUrl: string | null) => void;
  invalid?: boolean;
  describedBy?: string;
  disabled?: boolean;
  required?: boolean;
}

const ACCEPTED = 'image/jpeg,image/png,image/webp';

async function previewBlobUrl(mediaId: string): Promise<string | null> {
  const token = authStore.getAccessToken();
  const response = await fetch(`/api/v1/media/${encodeURIComponent(mediaId)}/content`, {
    headers: token ? { Authorization: `Bearer ${token}` } : undefined,
  });
  if (!response.ok) {
    return null;
  }
  return URL.createObjectURL(await response.blob());
}

export function BannerImageUploader({
  mediaId,
  onUploaded,
  invalid = false,
  describedBy,
  disabled = false,
  required = false,
}: BannerImageUploaderProps) {
  const inputRef = useRef<HTMLInputElement>(null);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [fileName, setFileName] = useState<string | null>(null);

  async function choose(file: File | undefined) {
    if (!file || busy) {
      return;
    }
    setBusy(true);
    setError(null);
    try {
      const uploaded = await bannersApi.upload(file);
      let preview: string | null = null;
      try {
        preview = await previewBlobUrl(uploaded.mediaId);
      } catch {
        preview = null;
      }
      setFileName(file.name);
      onUploaded(uploaded.mediaId, preview);
    } catch (reason) {
      setError(isApiError(reason) ? reason.message : 'The image could not be uploaded.');
    } finally {
      setBusy(false);
      if (inputRef.current) {
        inputRef.current.value = '';
      }
    }
  }

  return (
    <div className="space-y-2">
      <input
        ref={inputRef}
        id="banner-image"
        type="file"
        accept={ACCEPTED}
        className="sr-only"
        aria-invalid={invalid || undefined}
        aria-required={required || undefined}
        aria-describedby={describedBy}
        disabled={disabled || busy}
        onChange={(event) => void choose(event.target.files?.[0])}
      />
      <div className="flex flex-wrap items-center gap-3">
        <Button
          variant="secondary"
          busy={busy}
          disabled={disabled}
          onClick={() => inputRef.current?.click()}
        >
          <Upload aria-hidden="true" className="h-4 w-4" />
          {mediaId ? 'Replace image' : 'Upload image'}
        </Button>
        <p className="text-sm text-text-muted">
          {fileName ?? (mediaId ? 'Image attached.' : 'JPEG, PNG or WebP, up to 5 MB.')}
        </p>
      </div>
      {error ? (
        <Alert variant="danger" title="Image upload failed">
          {error}
        </Alert>
      ) : null}
    </div>
  );
}
