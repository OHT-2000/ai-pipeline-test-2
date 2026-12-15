import { useRef, useState } from 'react';
import { ArrowDown, ArrowUp, ImagePlus, Star, Trash2 } from 'lucide-react';
import { Button } from '../../components/ui/Button';
import { Alert } from '../../components/ui/Alert';
import { isApiError } from '../../lib/errors';
import { listingsApi } from './listingsApi';
import type { ListingManageView } from './listingTypes';

export interface ImageUploaderProps {
  listing: ListingManageView | null;
  onUpdated: (listing: ListingManageView) => void;
  disabled?: boolean;
}

export function ImageUploader({ listing, onUpdated, disabled = false }: ImageUploaderProps) {
  const inputRef = useRef<HTMLInputElement>(null);
  const [busy, setBusy] = useState(false);
  const [message, setMessage] = useState<string | null>(null);
  const [error, setError] = useState<string | null>(null);

  const images = listing?.images ?? [];

  async function run(action: () => Promise<ListingManageView>, success: string) {
    setBusy(true);
    setError(null);
    setMessage(null);
    try {
      const updated = await action();
      onUpdated(updated);
      setMessage(success);
    } catch (reason) {
      setError(isApiError(reason) ? reason.message : 'The image could not be updated.');
    } finally {
      setBusy(false);
    }
  }

  async function upload(file: File | undefined) {
    if (!file || !listing) {
      return;
    }
    if (file.size > 5 * 1024 * 1024) {
      setError('Each image must be 5 MB or smaller.');
      return;
    }
    setBusy(true);
    setError(null);
    setMessage(null);
    try {
      const media = await listingsApi.upload(file);
      const updated = await listingsApi.attachImage(listing.id, media.mediaId, images.length === 0);
      onUpdated(updated);
      setMessage('Image uploaded and attached.');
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
    <section id="listing-images" tabIndex={-1} className="space-y-3" aria-labelledby="listing-images-heading">
      <div>
        <h2 id="listing-images-heading" className="text-lg font-semibold">Images</h2>
        <p className="text-sm text-text-muted">
          Add up to 8 JPEG, PNG or WebP images (400×400 to 6000×6000, max 5 MB). Choose one primary image.
        </p>
      </div>

      {!listing ? (
        <Alert variant="info" title="Save the draft first">
          Save this draft before uploading images.
        </Alert>
      ) : (
        <>
          <input
            ref={inputRef}
            type="file"
            accept="image/jpeg,image/png,image/webp"
            className="sr-only"
            id="listing-image-file"
            aria-label="Choose an image file"
            disabled={disabled || busy || images.length >= 8}
            onChange={(event) => void upload(event.target.files?.[0])}
          />
          <Button
            variant="secondary"
            onClick={() => inputRef.current?.click()}
            disabled={disabled || busy || images.length >= 8}
            busy={busy}
          >
            <ImagePlus aria-hidden="true" className="h-4 w-4" />
            Upload image
          </Button>
          {images.length >= 8 ? (
            <p className="text-sm text-text-muted">The maximum of 8 images has been reached.</p>
          ) : null}
        </>
      )}

      {message ? <p role="status" className="text-sm text-success">{message}</p> : null}
      {error ? <Alert variant="danger" title="Image problem">{error}</Alert> : null}

      {images.length > 0 ? (
        <ul className="grid gap-3 tablet:grid-cols-2">
          {images.map((image, index) => (
            <li key={image.id} className="overflow-hidden rounded-md border border-border bg-surface">
              <img
                src={image.previewUrl}
                alt={`Listing image ${index + 1}${image.primary ? ', primary' : ''}`}
                className="aspect-[4/3] w-full bg-surface-muted object-contain"
              />
              <div className="space-y-2 p-3">
                <div className="flex flex-wrap items-center gap-2">
                  <span className="text-sm font-medium">Image {index + 1}</span>
                  {image.primary ? (
                    <span className="rounded-full bg-primary px-2 py-0.5 text-xs font-semibold text-on-primary">
                      Primary
                    </span>
                  ) : null}
                  <span className="text-xs text-text-muted">{image.width}×{image.height}</span>
                </div>
                <div className="flex flex-wrap gap-2">
                  <Button
                    variant="secondary"
                    aria-label={`Move image ${index + 1} up`}
                    disabled={disabled || busy || index === 0}
                    onClick={() => void run(
                      () => listingsApi.reorderImage(listing!.id, image.id, index - 1),
                      'Image order updated.',
                    )}
                  >
                    <ArrowUp aria-hidden="true" className="h-4 w-4" />
                  </Button>
                  <Button
                    variant="secondary"
                    aria-label={`Move image ${index + 1} down`}
                    disabled={disabled || busy || index === images.length - 1}
                    onClick={() => void run(
                      () => listingsApi.reorderImage(listing!.id, image.id, index + 1),
                      'Image order updated.',
                    )}
                  >
                    <ArrowDown aria-hidden="true" className="h-4 w-4" />
                  </Button>
                  <Button
                    variant="secondary"
                    aria-label={`Make primary - image ${index + 1}`}
                    disabled={disabled || busy || image.primary}
                    onClick={() => void run(
                      () => listingsApi.attachImage(listing!.id, image.mediaId, true),
                      'Primary image updated.',
                    )}
                  >
                    <Star aria-hidden="true" className="h-4 w-4" />
                    Make primary
                  </Button>
                  <Button
                    variant="danger"
                    aria-label={`Remove image ${index + 1}`}
                    disabled={disabled || busy}
                    onClick={() => void run(
                      () => listingsApi.removeImage(listing!.id, image.id),
                      'Image removed.',
                    )}
                  >
                    <Trash2 aria-hidden="true" className="h-4 w-4" />
                    Remove
                  </Button>
                </div>
              </div>
            </li>
          ))}
        </ul>
      ) : listing ? (
        <p className="text-sm text-text-muted">No images yet. Add at least one before publishing.</p>
      ) : null}
    </section>
  );
}
