import React from "react";
import { cn } from "@/lib/utils";

const FALLBACK_IMAGE_URL = `${import.meta.env.BASE_URL || "./"}avatar-placeholder.svg`;

function isLocalSource(src) {
  return typeof src === "string" && (
    src.startsWith("/") ||
    src.startsWith("./") ||
    src.startsWith("../") ||
    src.startsWith("data:") ||
    src.startsWith("blob:")
  );
}

const Image = React.forwardRef(({ src, alt = "", className, fittingType = "fill", onError, ...props }, ref) => {
  const safeSrc = isLocalSource(src) ? src : FALLBACK_IMAGE_URL;
  return (
    <img
      ref={ref}
      src={safeSrc}
      alt={alt}
      className={cn(fittingType === "fit" ? "object-contain" : "object-cover", className)}
      onError={(event) => {
        if (event.currentTarget.src !== FALLBACK_IMAGE_URL) event.currentTarget.src = FALLBACK_IMAGE_URL;
        onError?.(event);
      }}
      {...props}
    />
  );
});
Image.displayName = "Image";

export { Image };
