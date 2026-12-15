import { useEffect, useState } from 'react';
import { ImageOff } from 'lucide-react';
import { Dialog } from '../../components/ui/Dialog';
import type { CatalogImage } from './catalogTypes';

export function ImageGallery({ title, images }: { title: string; images: CatalogImage[] }) {
  const [active, setActive] = useState(0);
  const [open, setOpen] = useState(false);

  useEffect(() => {
    setActive(0);
    setOpen(false);
  }, [images]);

  if (images.length === 0) {
    return (
      <div className="flex aspect-[16/9] items-center justify-center rounded-md border border-border bg-surface-muted text-text-muted">
        <ImageOff aria-hidden="true" className="h-10 w-10" />
        <span className="sr-only">No images for this listing</span>
      </div>
    );
  }

  const current = images[Math.min(active, images.length - 1)];
  if (!current) {
    return null;
  }

  return (
    <div className="space-y-3">
      <button
        type="button"
        className="focus-ring block w-full overflow-hidden rounded-md border border-border bg-surface-muted"
        aria-label={`Open image ${active + 1} of ${images.length} full size`}
        onClick={() => setOpen(true)}
      >
        <img src={current.previewUrl} alt={title} className="aspect-[16/9] w-full object-cover" />
      </button>

      {images.length > 1 ? (
        <ul aria-label="Listing image thumbnails" className="flex flex-wrap gap-2">
          {images.map((image, index) => (
            <li key={image.id}>
              <button
                type="button"
                aria-label={`View image ${index + 1}`}
                aria-pressed={index === active}
                className={
                  index === active
                    ? 'focus-ring overflow-hidden rounded-sm border-2 border-primary'
                    : 'focus-ring overflow-hidden rounded-sm border border-border-control'
                }
                onClick={() => setActive(index)}
              >
                <img src={image.previewUrl} alt="" className="h-16 w-20 object-cover" />
              </button>
            </li>
          ))}
        </ul>
      ) : null}

      <Dialog
        open={open}
        onOpenChange={setOpen}
        title="Full-size image"
        description={title}
        size="lg"
        closeLabel="Close full-size image"
      >
        <img src={current.previewUrl} alt={`${title} — image ${active + 1}`} className="max-h-[70vh] w-full object-contain" />
      </Dialog>
    </div>
  );
}
