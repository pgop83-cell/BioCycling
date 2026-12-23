package com.biocycling.core

/** Fuentes consultadas para los rangos y consejos de la app. */
enum class Source(val short: String, val title: String, val url: String) {
    MILLOUR("Millour 2019", "Cycling Biomechanics Optimization: rodilla dinámica de 33-43° a baja intensidad", "https://pubmed.ncbi.nlm.nih.gov/31834181/"),
    HOLLIDAY("Holliday y Swart 2021", "Medidas y rangos de posición en 50 ciclistas de carretera", "https://pmc.ncbi.nlm.nih.gov/articles/PMC9219349"),
    WAINWRIGHT("Wainwright (revisión)", "Revisión sistemática sobre la optimización de la posición en ciclismo", "https://eprints.leedsbeckett.ac.uk/id/eprint/11317/7/CyclingPositionOptimisationASystematicReviewOfTheImpactOfPositionalChangesOnBiomechanicalAndPhysiologicalFactorsInCyclingPV-WAINWRIGHT.pdf"),
    BINI_REVIEW("Revisión de rodilla 2017", "Ajuste de la bicicleta y lesión de rodilla: revisión", "https://pmc.ncbi.nlm.nih.gov/articles/PMC5717478"),
    ENCARNACION("ISBS, altura de sillín", "Altura de sillín en función de la entrepierna y el ángulo de rodilla", "https://ojs.ub.uni-konstanz.de/cpa/article/view/4814/4454"),
    WILLIAMS("Williams y col. (ISBS)", "Perspectiva clínica de la posición del ciclista de resistencia", "https://ojs.ub.uni-konstanz.de/cpa/article/view/5897/5383"),
    MARTIN_KIDS("Martin 2002", "Longitud de biela y potencia máxima en niños de 8 a 11 años", "https://bvbvf1.bib-bvb.de/vufind/PrimoRecord/cdi_proquest_miscellaneous_71656607"),
    BURRUS("Burrus 2021", "Bielas cortas y economía de pedaleo en principiantes", "https://pmc.ncbi.nlm.nih.gov/articles/PMC8758175"),
    LBP_REVIEW("Barrajón 2026", "Efecto del ajuste de la bici en el dolor lumbar: revisión sistemática", "https://pmc.ncbi.nlm.nih.gov/articles/PMC12907770"),
    KNEE_PAIN("Revisión 2018", "Dolor de rodilla en ciclistas: revisión", "https://pmc.ncbi.nlm.nih.gov/articles/PMC5973630"),
    POSE_VALIDATION("Validación 2023", "Precisión de redes neuronales, incluida la de esta app, midiendo ciclistas", "https://link.springer.com/article/10.1007/s11332-023-01075-7"),
    BRITISH_CYCLING("British Cycling", "Ajuste de bicicletas infantiles", "https://www.britishcycling.org.uk/knowledge/skills/article/izn20161223-Set-up-Children%E2%80%99s-Bike-Fit-0"),
    KIDS_RACING("Kids Racing", "Guía de ajuste para ciclistas infantiles y juveniles", "https://kidsracing.co.uk/blogs/bikes/guide-kids-bikefit-youth-junior-cyclists"),
    CYCLINGNEWS("Cyclingnews", "Guía completa de ajuste", "https://www.cyclingnews.com/features/bike-fit-guide/"),
    HSS("HSS Nueva York", "Lesiones frecuentes en ciclismo", "https://www.hss.edu/health-library/move-better/common-cycling-injuries"),
    OSU("Ohio State", "Lesiones y ajuste de la bici", "https://health.osu.edu/wellness/exercise-and-nutrition/cycling-injuries-and-bike-pain"),
    AAFP("AAFP 2011", "Osteocondrosis: dolor en huesos en crecimiento", "https://www.aafp.org/pubs/afp/issues/2011/0201/p285.html"),
    SCHN("Hospital infantil de Sídney", "Enfermedad de Osgood-Schlatter", "https://www.schn.health.nsw.gov.au/factsheets/osgood-schlatter-disease"),
    NHS_LIMP("NHS", "Cojera en niños: cuándo acudir a urgencias", "https://www.nhs.uk/symptoms/limp-in-children/"),
    AAP("Academia Americana de Pediatría", "Prevenir lesiones por sobrecarga", "https://www.healthychildren.org/English/health-issues/injuries-emergencies/sports-injuries/pages/Preventing-Overuse-Injuries.aspx"),
}
