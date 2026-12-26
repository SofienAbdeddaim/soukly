package com.soukly.listing.search;

import java.util.List;
import java.util.Map;

/**
 * Everyday words for the things of each subcategory, beyond its label: the singular of the Arabic plurals
 * (شقة for شقق), the Tunisian words (karhba, كرهبة) and the names of the common items ("frigo", "canapé"). A query word
 * that names one finds the listings of the subcategory even when their title says otherwise. Brands are left out:
 * "samsung" is a phone, a TV or a fridge, and its listings are found by their text.
 */
final class CategoryKeywords {

    static final Map<String, List<String>> BY_SUBCATEGORY = Map.ofEntries(
            Map.entry("vehicles.cars", List.of("voiture", "auto", "automobile", "vehicule", "karhba", "karhbet",
                    "berline", "citadine", "4x4", "suv", "car", "سيارة", "كرهبة", "كرهبه")),
            Map.entry("vehicles.motorcycles", List.of("moto", "scooter", "mobylette", "motorbike", "motor",
                    "موتور", "موتو", "سكوتر")),
            Map.entry("vehicles.utility", List.of("camion", "camionnette", "fourgon", "utilitaire", "pickup", "van",
                    "truck", "شاحنة", "كميون")),
            Map.entry("vehicles.parts", List.of("piece", "pneu", "jante", "phare", "pare-choc", "tire", "spare",
                    "قطعة", "عجلة")),
            Map.entry("real-estate.apartments", List.of("appartement", "appart", "studio", "duplex", "flat",
                    "شقة")),
            Map.entry("real-estate.houses", List.of("maison", "villa", "etage", "house", "دار", "منزل", "فيلا")),
            Map.entry("real-estate.land", List.of("terrain", "lot", "lotissement", "plot", "ارض", "قطعة")),
            Map.entry("real-estate.commercial", List.of("bureau", "local", "commerce", "magasin", "depot",
                    "boutique", "office", "shop", "محل", "مكتب", "مستودع")),
            Map.entry("real-estate.roommates", List.of("colocation", "coloc", "colocataire", "roommate",
                    "flatshare")),
            Map.entry("real-estate.holiday-rentals", List.of("vacances", "estivale", "holiday", "عطلة", "مصيف")),
            Map.entry("services.tutoring", List.of("cours", "soutien", "professeur", "prof", "lesson", "tutor",
                    "درس", "دروس")),
            Map.entry("services.home-repair", List.of("plombier", "plomberie", "electricien", "peintre", "peinture",
                    "travaux", "renovation", "reparation", "plumber", "electrician", "سباك", "كهربائي", "دهان")),
            Map.entry("services.moving", List.of("demenagement", "demenageur", "transport", "moving", "نقل")),
            Map.entry("services.events", List.of("mariage", "fete", "traiteur", "photographe", "wedding", "عرس",
                    "حفلة")),
            Map.entry("services.beauty", List.of("coiffure", "coiffeuse", "esthetique", "maquillage", "manucure",
                    "hairdresser", "حلاقة", "تجميل")),
            Map.entry("home.furniture", List.of("meuble", "canape", "salon", "lit", "matelas", "armoire", "table",
                    "chaise", "commode", "sofa", "bed", "chair", "اثاث", "سرير", "صالون", "خزانة")),
            Map.entry("home.appliances", List.of("frigo", "refrigerateur", "congelateur", "climatiseur", "clim",
                    "climatisation", "four", "cuisiniere", "micro-onde", "lave-linge", "lave-vaisselle", "fridge",
                    "ثلاجة", "مكيف", "فرن", "غسالة")),
            Map.entry("home.decor", List.of("deco", "tapis", "rideau", "lustre", "tableau", "miroir", "زربية")),
            Map.entry("home.garden-diy", List.of("jardin", "outil", "outillage", "perceuse", "tondeuse", "garden",
                    "tool", "حديقة")),
            Map.entry("multimedia.phones", List.of("telephone", "smartphone", "mobile", "gsm", "phone", "هاتف",
                    "تلفون", "بورتابل")),
            Map.entry("multimedia.computers", List.of("ordinateur", "pc", "laptop", "computer", "حاسوب")),
            Map.entry("multimedia.tablets", List.of("tablette", "tablet")),
            Map.entry("multimedia.tv-audio", List.of("tv", "tele", "television", "televiseur", "ecran", "enceinte",
                    "casque", "speaker", "تلفزة", "تلفاز")),
            Map.entry("multimedia.gaming", List.of("console", "playstation", "ps4", "ps5", "xbox", "nintendo",
                    "manette", "jeu", "game", "لعبة")),
            Map.entry("multimedia.cameras", List.of("camera", "objectif", "drone", "كاميرا")),
            Map.entry("fashion.clothing", List.of("vetement", "robe", "pantalon", "veste", "manteau", "chemise",
                    "jean", "jebba", "clothes", "dress", "ملابس", "جبة")),
            Map.entry("fashion.shoes", List.of("chaussure", "basket", "sandale", "botte", "sneakers", "shoe",
                    "حذاء", "صباط")),
            Map.entry("fashion.watches-jewelry", List.of("montre", "bijou", "bague", "collier", "bracelet", "watch",
                    "ساعة", "ذهب", "خاتم")),
            Map.entry("fashion.bags-accessories", List.of("sac", "sacoche", "valise", "portefeuille", "bag",
                    "حقيبة", "شنطة")),
            Map.entry("fashion.baby-kids", List.of("bebe", "enfant", "poussette", "jouet", "baby", "kid", "رضيع",
                    "طفل")),
            Map.entry("leisure.sports", List.of("fitness", "musculation", "football", "gym",
                    "رياضة")),
            Map.entry("leisure.bikes", List.of("velo", "vtt", "bicyclette", "bike", "بسكلات", "دراجة")),
            Map.entry("leisure.books", List.of("livre", "roman", "book", "كتاب")),
            Map.entry("leisure.music", List.of("guitare", "piano", "violon", "darbouka", "oud", "guitar", "عود",
                    "قيتارة")),
            Map.entry("animals.dogs", List.of("chien", "chiot", "dog", "puppy", "كلب")),
            Map.entry("animals.cats", List.of("chat", "chaton", "cat", "kitten", "قطوس", "قطة")),
            Map.entry("animals.birds", List.of("oiseau", "perroquet", "canari", "bird", "عصفور", "طير")),
            Map.entry("animals.pet-supplies", List.of("croquette", "cage", "aquarium", "laisse")));

    private CategoryKeywords() {
    }
}
