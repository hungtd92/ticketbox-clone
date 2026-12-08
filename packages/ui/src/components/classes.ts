import { extendTailwindMerge } from "tailwind-merge";

export const mergeClasses = extendTailwindMerge({
  extend: {
    classGroups: {
      "font-size": [{ text: [
        "label-sm", "label-md", "label-lg",
        "body-sm", "body-md", "body-lg", "title-md", "title-lg",
        "headline-sm", "headline-md", "headline-lg", "headline-lg-mobile",
        "display-lg", "display-lg-mobile", "mono-sm", "mono-md",
      ] }],
    },
  },
});
