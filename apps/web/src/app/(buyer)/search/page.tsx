import { CatalogFiltersBar } from "../../../features/catalog/catalog-filters";
import { catalogFilters } from "../../../features/catalog/model";
import { SearchResults } from "../../../features/catalog/search-results";

type SearchParams = Promise<Record<string, string | string[] | undefined>>;

export default async function SearchPage({ searchParams }: { searchParams: SearchParams }) {
  const { q, category, city, when, price, page } = await searchParams;
  const term = typeof q === "string" ? q.trim() : "";
  const number = typeof page === "string" && /^\d+$/.test(page) ? Number(page) : 1;
  const pageNumber = number >= 1 && number <= 2_147_483_647 ? number : 1;
  const filters = catalogFilters(category, city, when, price);

  return (
    <section aria-labelledby="search-heading" className="space-y-gutter-xl">
      <h1 id="search-heading" className="break-words text-headline-lg-mobile md:text-headline-lg font-bold">
        {term ? `Kết quả tìm kiếm cho “${term}”` : "Tìm kiếm sự kiện"}
      </h1>
      <CatalogFiltersBar filters={filters} searchTerm={term} />
      <SearchResults term={term} filters={filters} page={pageNumber} />
    </section>
  );
}
