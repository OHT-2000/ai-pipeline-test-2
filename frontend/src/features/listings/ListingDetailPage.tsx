import { useParams } from 'react-router-dom';
import { PlaceholderPage } from '../../components/pages/PlaceholderPage';

export function ListingDetailPage() {
  const { id } = useParams<{ id: string }>();
  return (
    <PlaceholderPage
      title="Listing"
      description={`Listing details for ${id ?? 'this item'} arrive with the catalog feature. This page is a shell placeholder.`}
    />
  );
}
