import React from 'react';
import { ExternalLink, MapPin } from 'lucide-react';
import { googleMapsEmbedUrl, googleMapsLink, type MapTarget } from '../../lib/googleMaps';

export interface LocationMapProps extends MapTarget {
  label?: string;
  height?: number;
}

/** Google Maps preview of a coordinate or an address, with a link that opens Google Maps. */
export const LocationMap: React.FC<LocationMapProps> = ({ latitude, longitude, address, label = 'Location on Google Maps', height = 220 }) => {
  const target = { latitude, longitude, address };
  const embed = googleMapsEmbedUrl(target);
  const link = googleMapsLink(target);
  if (!embed || !link) return null;
  return (
    <figure className="space-y-2">
      <div className="overflow-hidden rounded-xl border border-slate-200 dark:border-slate-700 bg-slate-100 dark:bg-slate-800">
        <iframe
          key={embed}
          title={label}
          src={embed}
          width="100%"
          height={height}
          style={{ border: 0, display: 'block' }}
          loading="lazy"
          referrerPolicy="no-referrer-when-downgrade"
          allowFullScreen
        />
      </div>
      <figcaption className="flex flex-wrap items-center justify-between gap-2 text-xs text-slate-500">
        <span className="flex items-center gap-1"><MapPin className="w-3.5 h-3.5" />{label}</span>
        <a href={link} target="_blank" rel="noopener noreferrer" className="flex items-center gap-1 font-semibold text-teal-700 dark:text-teal-300 underline">
          Open in Google Maps <ExternalLink className="w-3.5 h-3.5" />
        </a>
      </figcaption>
    </figure>
  );
};
