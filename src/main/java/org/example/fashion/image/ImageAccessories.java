package org.example.fashion.image;

import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

/** Interpret visible accessory labels without treating every model-detected object as clothing. */
final class ImageAccessories {
    private ImageAccessories() {}

    private static final Pattern CORE = Pattern.compile(
            "包(?:包)?|手袋|背囊|帽|围巾|丝巾|领巾|披肩|领带|领结|"+
            "\\b(?:handbags?|bags?|purses?|backpacks?|clutches|clutch|totes?|satchels?|"+
            "hats?|caps?|beanies?|berets?|fedoras?|scarves|scarf|shawls?|ties?|bow[ -]?ties?)\\b",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern OTHER_FASHION = Pattern.compile(
            "腰带|皮带|眼镜|墨镜|手套|发饰|发箍|发夹|首饰|耳环|耳钉|项链|手链|手镯|戒指|手表|腕表|胸针|"+
            "\\b(?:belts?|sunglasses|eyeglasses|glasses|gloves?|hairbands?|headbands?|hairclips?|"+
            "jewel(?:le)?ry|earrings?|necklaces?|bracelets?|bangles?|rings?|watches|watch|wristwatches|wristwatch|brooches|brooch)\\b",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern NON_ACCESSORY = Pattern.compile(
            "纹身|指甲油|美甲|自行车|背景|服装上的|衣服上的|"+
            "\\b(?:tattoos?|nail[ -]?polish|manicure|bicycles?|bikes?|background|garments?|shirts?|trousers?|jeans)\\b",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern NEGATED = Pattern.compile(
            "^(?:无|没有|未见|不含)|\\b(?:no|without|none|not visible|not present)\\b",Pattern.CASE_INSENSITIVE);

    static List<String> visible(List<String> labels) {
        return labels.stream().filter(ImageAccessories::fashion).distinct().toList();
    }

    static boolean fashion(String label) {
        if(label==null || label.isBlank()) return false;
        String text=label.strip().toLowerCase(Locale.ROOT);
        return !NEGATED.matcher(text).find() && !NON_ACCESSORY.matcher(text).find()
                && (CORE.matcher(text).find() || OTHER_FASHION.matcher(text).find());
    }

    static int preference(List<String> labels) {
        return (int)visible(labels).stream().filter(label -> CORE.matcher(label).find()).count();
    }
}
