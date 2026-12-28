import { Pipe, PipeTransform } from '@angular/core';
import { DomSanitizer, SafeResourceUrl } from '@angular/platform-browser';

/**
 * Marks trusted embed URLs (e.g., YouTube/Vimeo APOD videos) as safe resource URLs.
 */
@Pipe({
  name: 'safe',
  standalone: true
})
export class SafePipe implements PipeTransform {
  constructor(private readonly sanitizer: DomSanitizer) {}

  transform(value: string, type: 'resourceUrl' = 'resourceUrl'): SafeResourceUrl {
    if (type !== 'resourceUrl') {
      throw new Error(`Unsupported SafePipe type: ${type}`);
    }
    return this.sanitizer.bypassSecurityTrustResourceUrl(value);
  }
}
