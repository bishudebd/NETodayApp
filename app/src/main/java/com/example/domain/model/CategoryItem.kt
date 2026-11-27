package com.example.domain.model

enum class CategoryGroup {
    JOBS,
    EDUCATION
}

enum class ArticleSortOrder(val label: String) {
    LATEST("Latest First"),
    OLDEST("Oldest First"),
    TITLE_ASC("Title (A–Z)")
}

enum class RegionFilter(
    val key: String,
    val label: String,
    val shortLabel: String,
    val subtitle: String,
    val wpTagSlugCandidates: List<String>,
    val searchKeywords: List<String>
) {
    ALL_INDIA(
        key = "all_india",
        label = "All India",
        shortLabel = "All India",
        subtitle = "Tripura, Northeast & Central India dispatches",
        wpTagSlugCandidates = emptyList(),
        searchKeywords = emptyList()
    ),
    TRIPURA(
        key = "tripura",
        label = "Tripura",
        shortLabel = "Tripura",
        subtitle = "TPSC, TRBT, Tripura University & State Govt.",
        wpTagSlugCandidates = listOf(
            "employment-tripura",
            "tripura",
            "tpsc-recruitment",
            "trbt-recruitment",
            "tripura-university",
            "tripura-state-co-operative-bank",
            "agmc-recruitment",
            "bms-tripura",
            "jrbt-syllabus"
        ),
        searchKeywords = listOf("Tripura", "TPSC", "TRBT", "Agartala")
    ),
    NORTHEAST(
        key = "northeast",
        label = "Northeast",
        shortLabel = "Northeast",
        subtitle = "Assam, Tripura, Meghalaya & NE Regional Desks",
        wpTagSlugCandidates = listOf(
            "assam-jobs",
            "neigrihms-recruitment",
            "assam-rifles",
            "assam-police",
            "assam-police-result",
            "employment-tripura",
            "tripura",
            "tpsc-recruitment",
            "trbt-recruitment",
            "tripura-university"
        ),
        searchKeywords = listOf("Assam", "Northeast", "Tripura", "Guwahati", "NEIGRIHMS", "Meghalaya")
    )
}

data class CategoryItem(
    val key: String,
    val title: String,
    val shortTitle: String,
    val subtitle: String,
    val group: CategoryGroup,
    val wpSlugCandidates: List<String>,
    val wpTagSlugCandidates: List<String> = emptyList(),
    val searchKeywords: List<String>,
    val resolvedWpId: Int? = null,
    val resolvedWpCategoryIds: List<Int> = emptyList(),
    val resolvedWpTagIds: List<Int> = emptyList(),
    val postCount: Int = 0
)

/**
 * Maps NEToday app sections to the live WordPress taxonomy on https://netoday.in/wp-json/wp/v2/.
 * Numeric WordPress category & tag IDs are NEVER hardcoded — they are resolved dynamically
 * at runtime from /wp/v2/categories and /wp/v2/tags using these verified slugs.
 */
object NetodayCatalog {
    val jobCategories: List<CategoryItem> = listOf(
        CategoryItem(
            key = "tripura-govt-jobs",
            title = "Tripura Government Jobs",
            shortTitle = "Tripura Jobs",
            subtitle = "TPSC, TRBT, Tripura Police & State Dept.",
            group = CategoryGroup.JOBS,
            wpSlugCandidates = listOf("tripura-govt-jobs", "tripura-jobs", "tripura-job", "tripura"),
            wpTagSlugCandidates = listOf(
                "employment-tripura",
                "tripura",
                "tpsc-recruitment",
                "trbt-recruitment",
                "tripura-university",
                "tripura-state-co-operative-bank",
                "agmc-recruitment",
                "bms-tripura"
            ),
            searchKeywords = listOf("Tripura", "TPSC", "TRBT", "Agartala")
        ),
        CategoryItem(
            key = "central-govt-jobs",
            title = "Central Government Jobs",
            shortTitle = "Central Govt",
            subtitle = "Ministries, PSUs & All India Recruitments",
            group = CategoryGroup.JOBS,
            wpSlugCandidates = listOf("recruitment", "employment-news", "central-govt-jobs", "govt-jobs"),
            wpTagSlugCandidates = listOf("recruitment", "employment-news"),
            searchKeywords = listOf("Recruitment", "Central Govt", "India", "Ministry")
        ),
        CategoryItem(
            key = "northeast-govt-jobs",
            title = "Northeast Government Jobs",
            shortTitle = "Northeast Jobs",
            subtitle = "Assam, Meghalaya, Manipur, Mizoram & NE States",
            group = CategoryGroup.JOBS,
            wpSlugCandidates = listOf("northeast-jobs", "northeast-govt-jobs", "assam-jobs", "north-east-jobs"),
            wpTagSlugCandidates = listOf(
                "assam-jobs",
                "neigrihms-recruitment",
                "assam-rifles",
                "assam-police",
                "employment-tripura"
            ),
            searchKeywords = listOf("Assam", "Northeast", "NEIGRIHMS", "Guwahati", "Meghalaya")
        ),
        CategoryItem(
            key = "banking-jobs",
            title = "Banking Jobs",
            shortTitle = "Banking",
            subtitle = "SBI, IBPS PO/Clerk, RBI, NABARD & RRBs",
            group = CategoryGroup.JOBS,
            wpSlugCandidates = listOf("banking-jobs", "bank-jobs", "banking"),
            wpTagSlugCandidates = listOf(
                "ibps-recruitment",
                "state-bank-of-india",
                "india-post-payment-bank",
                "indian-overseas-bank",
                "tripura-state-co-operative-bank",
                "sebi-recruitment",
                "life-insurance-corporation"
            ),
            searchKeywords = listOf("Bank", "IBPS", "SBI", "RBI")
        ),
        CategoryItem(
            key = "upsc",
            title = "UPSC",
            shortTitle = "UPSC",
            subtitle = "Civil Services, NDA, CDS, CAPF & IES",
            group = CategoryGroup.JOBS,
            wpSlugCandidates = listOf("upsc", "upsc-jobs", "civil-services"),
            wpTagSlugCandidates = listOf(
                "upsc-recruitment",
                "union-public-service-commission",
                "civil-services",
                "upsc-result"
            ),
            searchKeywords = listOf("UPSC", "IAS", "NDA", "CDS")
        ),
        CategoryItem(
            key = "ssc",
            title = "SSC",
            shortTitle = "SSC",
            subtitle = "CGL, CHSL, MTS, GD Constable & Selection Posts",
            group = CategoryGroup.JOBS,
            wpSlugCandidates = listOf("ssc", "ssc-jobs", "staff-selection"),
            wpTagSlugCandidates = listOf("ssc-recruitment", "ssc"),
            searchKeywords = listOf("SSC", "CGL", "CHSL", "MTS")
        ),
        CategoryItem(
            key = "railway",
            title = "Railway",
            shortTitle = "Railway",
            subtitle = "RRB NTPC, Group D, ALP, Technician & RPF",
            group = CategoryGroup.JOBS,
            wpSlugCandidates = listOf("railway", "railway-jobs", "rrb", "railways"),
            wpTagSlugCandidates = listOf("railway-recruitment", "railway", "rrb"),
            searchKeywords = listOf("Railway", "RRB", "RPF", "NFR")
        ),
        CategoryItem(
            key = "teaching-jobs",
            title = "Teaching Jobs",
            shortTitle = "Teaching",
            subtitle = "TET, CTET, EMRS, KVS, TRBT & Assistant Professor",
            group = CategoryGroup.JOBS,
            wpSlugCandidates = listOf("teaching-jobs", "teacher-jobs", "teaching", "faculty-jobs"),
            wpTagSlugCandidates = listOf("emrs-recruitment", "trbt-recruitment", "tet-result"),
            searchKeywords = listOf("Teacher", "Teaching", "TET", "EMRS", "Professor")
        ),
        CategoryItem(
            key = "police-defence",
            title = "Police and Defence",
            shortTitle = "Police & Defence",
            subtitle = "Army, Navy, Air Force, CRPF, BSF & State Police",
            group = CategoryGroup.JOBS,
            wpSlugCandidates = listOf("police-defence", "defence-jobs", "police-jobs", "defence", "police"),
            wpTagSlugCandidates = listOf(
                "indian-air-force",
                "indian-army-recruitment",
                "indian-army",
                "border-security-force",
                "bsf-recruitment",
                "crpf-recruitment",
                "indian-navy",
                "territorial-army",
                "assam-rifles",
                "assam-police"
            ),
            searchKeywords = listOf("Police", "Defence", "Army", "BSF", "CRPF", "Air Force")
        ),
        CategoryItem(
            key = "private-jobs",
            title = "Private Jobs",
            shortTitle = "Private Jobs",
            subtitle = "Walk-in Interviews, Corporate & Campus Drives",
            group = CategoryGroup.JOBS,
            wpSlugCandidates = listOf("private-jobs", "private", "corporate-jobs"),
            wpTagSlugCandidates = listOf("walk-in-interview"),
            searchKeywords = listOf("Walk-in", "Interview", "Private", "Company")
        ),
        CategoryItem(
            key = "apprenticeship-jobs",
            title = "Apprenticeship Jobs",
            shortTitle = "Apprenticeship",
            subtitle = "ITI, Diploma, Graduate Apprentice & Internships",
            group = CategoryGroup.JOBS,
            wpSlugCandidates = listOf("internship", "apprenticeship", "apprenticeship-jobs", "apprentice"),
            wpTagSlugCandidates = listOf("apprentice", "pm-internship", "internship"),
            searchKeywords = listOf("Apprentice", "Apprenticeship", "Internship", "ITI")
        )
    )

    val educationCategories: List<CategoryItem> = listOf(
        CategoryItem(
            key = "admit-cards",
            title = "Admit Cards",
            shortTitle = "Admit Cards",
            subtitle = "Download hall tickets & exam city slips",
            group = CategoryGroup.EDUCATION,
            wpSlugCandidates = listOf("admit-card", "admit-cards", "hall-ticket"),
            wpTagSlugCandidates = listOf("admit-card"),
            searchKeywords = listOf("Admit Card", "Hall Ticket", "Call Letter")
        ),
        CategoryItem(
            key = "exam-results",
            title = "Exam Results",
            shortTitle = "Results",
            subtitle = "Merit lists, cut-offs & scorecards",
            group = CategoryGroup.EDUCATION,
            wpSlugCandidates = listOf("results", "result", "exam-results", "exam-result"),
            wpTagSlugCandidates = listOf("exam-result", "tet-result", "upsc-result", "assam-police-result"),
            searchKeywords = listOf("Result", "Merit List", "Cut Off")
        ),
        CategoryItem(
            key = "answer-keys",
            title = "Answer Keys",
            shortTitle = "Answer Keys",
            subtitle = "Provisional & final official answer keys",
            group = CategoryGroup.EDUCATION,
            wpSlugCandidates = listOf("answer-key", "answer-keys"),
            wpTagSlugCandidates = listOf("answer-key"),
            searchKeywords = listOf("Answer Key", "Response Sheet")
        ),
        CategoryItem(
            key = "syllabus",
            title = "Syllabus",
            shortTitle = "Syllabus",
            subtitle = "Updated exam patterns & topic PDFs",
            group = CategoryGroup.EDUCATION,
            wpSlugCandidates = listOf("syllabus", "exam-syllabus", "exam-pattern"),
            wpTagSlugCandidates = listOf("syllabus", "jrbt-syllabus"),
            searchKeywords = listOf("Syllabus", "Exam Pattern")
        ),
        CategoryItem(
            key = "previous-year-papers",
            title = "Previous Year Question Papers",
            shortTitle = "PYQ Papers",
            subtitle = "Exam notices, solved papers & preparation guides",
            group = CategoryGroup.EDUCATION,
            wpSlugCandidates = listOf("previous-year-question-papers", "question-papers", "previous-papers", "pyq", "examination"),
            wpTagSlugCandidates = listOf("examination", "entrance-exam"),
            searchKeywords = listOf("Question Paper", "Previous Year", "Examination")
        ),
        CategoryItem(
            key = "scholarships",
            title = "Scholarships",
            shortTitle = "Scholarships",
            subtitle = "NSP, NEC, Post-Matric & State Fellowships",
            group = CategoryGroup.EDUCATION,
            wpSlugCandidates = listOf("scholarship", "scholarships", "fellowship"),
            wpTagSlugCandidates = listOf("scholarship"),
            searchKeywords = listOf("Scholarship", "NSP", "Fellowship")
        ),
        CategoryItem(
            key = "government-schemes",
            title = "Government Schemes",
            shortTitle = "Govt Schemes",
            subtitle = "Tripura & Central student/citizen welfare schemes",
            group = CategoryGroup.EDUCATION,
            wpSlugCandidates = listOf("government-schemes", "govt-schemes", "schemes", "yojana", "topics"),
            wpTagSlugCandidates = listOf("pm-scheme"),
            searchKeywords = listOf("Scheme", "Yojana", "PM", "Mission")
        ),
        CategoryItem(
            key = "education-updates",
            title = "Education Updates",
            shortTitle = "Education",
            subtitle = "Admissions, Examinations, TBSE, Kokborok & Universities",
            group = CategoryGroup.EDUCATION,
            wpSlugCandidates = listOf("admission", "examination", "kokborok", "topics", "education", "education-updates"),
            wpTagSlugCandidates = listOf("admission", "examination", "kokborok", "entrance-exam"),
            searchKeywords = listOf("Admission", "Education", "University", "Examination", "TBSE")
        )
    )

    val allCategories: List<CategoryItem> = jobCategories + educationCategories

    fun findByKey(key: String): CategoryItem? = allCategories.firstOrNull { it.key == key }
}
