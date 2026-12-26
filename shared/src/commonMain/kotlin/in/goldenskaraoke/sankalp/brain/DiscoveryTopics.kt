package `in`.goldenskaraoke.sankalp.brain

/** IDs are offsets in an append-only resource directory, independent of reminder and coaching IDs. */
internal enum class DiscoveryGroup(val label: String) {
    Maths("Maths"), Science("Science"), Society("Our world"), Words("Language"),
    Tech("Technology"), Arts("Creative skills"), Life("Everyday skills")
}

internal data class DiscoveryTopic(
    val id: Int, val group: DiscoveryGroup, val subject: String, val name: String, val question: String
)

/** Short search terms are paired with a subject-specific exercise for the note and message editors. */
internal fun discoveryTopics(): List<DiscoveryTopic> = buildList {
    fun unit(group: DiscoveryGroup, subject: String, question: String, terms: String) {
        val names = terms.trim().lines().flatMap { it.trim().split("|") }
        require(names.size == 20 && names.none { it.isBlank() })
        for (name in names) add(DiscoveryTopic(size, group, subject, name, question))
    }

    val maths = DiscoveryGroup.Maths
    unit(maths, "Numbers", "Can you show the same idea with a picture and with numbers?", """
        Fractions|Decimal numbers|Prime numbers|Place value|Negative numbers
        Ratios and proportions|Percentages|Factors and multiples|Divisibility rules|Square roots
        Order of operations|Rounding numbers|Recurring decimals|Mixed fractions|Number lines
        Absolute value|Scientific notation|Cube roots|Powers of ten|Roman numerals
    """)
    unit(maths, "Algebra", "Which quantities can change while the relationship stays true?", """
        Linear equations|Quadratic equations|Arithmetic progressions|Geometric sequences|Algebraic identities
        Simultaneous equations|Polynomials|Linear inequalities|Factorising quadratics|Quadratic formula
        Completing the square|Algebraic fractions|Laws of exponents|Logarithms|Complex numbers
        Binomial theorem|Inverse functions|Composite functions|Rational expressions|Systems of inequalities
    """)
    unit(maths, "Geometry", "Which measurements would you need to draw a different example?", """
        Triangle congruence|Similar triangles|Pythagorean theorem|Circle theorems|Parallel lines
        Area of a circle|Surface area of a cylinder|Volume of a sphere|Polygon angles|Coordinate geometry
        Distance formula|Equation of a line|Midpoint formula|Geometric constructions|Lines of symmetry
        Congruent shapes|Tessellations|Volume of a cone|Rectangular prisms|Angles in a triangle
    """)
    unit(maths, "Trigonometry and vectors", "Can you label a sketch before choosing a formula?", """
        Trigonometric ratios|Unit circle|Radians and degrees|Sine rule|Cosine rule
        Trigonometric identities|Inverse trigonometric functions|Heights and distances|Sine graphs|Tangent graphs
        Double angle formulas|Angle addition formulas|Vector addition|Dot product|Cross product
        Unit vectors|Vector projection|Direction cosines|Polar coordinates|Three dimensional geometry
    """)
    unit(maths, "Calculus", "What does the graph show that the formula alone might hide?", """
        Limits of functions|Continuity of functions|Derivatives|Chain rule|Product rule
        Quotient rule|Implicit differentiation|Related rates|Stationary points|Curve sketching
        Definite integrals|Indefinite integrals|Integration by parts|Integration by substitution|Area under a curve
        Fundamental theorem of calculus|Differential equations|Partial derivatives|Taylor series|L'Hopital's rule
    """)
    unit(maths, "Data and chance", "What would you conclude from a small sample, and what is still unknown?", """
        Probability|Mean median and mode|Histograms|Box plots|Standard deviation
        Scatter plots|Conditional probability|Independent events|Normal distribution|Binomial distribution
        Permutations and combinations|Venn diagrams|Tree diagrams in probability|Sampling methods|Correlation and causation
        Quartiles|Linear regression|Expected value|Bayes theorem|Confidence intervals
    """)

    val science = DiscoveryGroup.Science
    unit(science, "Motion and forces", "What changes if you double one quantity and leave the others alone?", """
        Newton's laws of motion|Friction|Gravity|Velocity and acceleration|Momentum
        Circular motion|Simple harmonic motion|Projectile motion|Conservation of energy|Work and power
        Buoyancy|Fluid pressure|Centre of mass|Rotational motion|Elasticity in physics
        Torque|Simple machines|Free body diagrams|Motion graphs|Escape velocity
    """)
    unit(science, "Light and energy", "Where can you observe this effect without special equipment?", """
        Reflection of light|Refraction of light|Convex lenses|Concave mirrors|Dispersion of light
        Sound waves|Doppler effect|Electromagnetic spectrum|Electric current|Resistance in circuits
        Magnetic fields|Electromagnetic induction|Thermal conduction|Thermal expansion|Latent heat
        Wave interference|Diffraction of light|Static electricity|Solar cells|Renewable energy
    """)
    unit(science, "Chemistry concepts", "Which observations help distinguish two explanations of this change?", """
        Atomic structure|Periodic table|Covalent bonding|Ionic bonding|States of matter
        Chemical equilibrium|Mole concept|Oxidation and reduction|Solubility|Chemical equations
        Isotopes|Electron configuration|Intermolecular forces|Acids and bases|Evaporation and condensation
        Mixtures and compounds|Crystallisation|Carbon cycle|Polymers|Conservation of mass
    """)
    unit(science, "Life science", "How does this part help the whole living system work?", """
        Photosynthesis|Plant respiration|Food chains|Plant cells|Animal cells
        Pollination|Seed dispersal|Transpiration|Animal adaptations|Ecosystems
        Biodiversity|Plant tissues|Animal classification|Natural selection|Human digestion
        Circulatory system|Human skeleton|Sense organs|Plant reproduction|Marine food webs
    """)
    unit(science, "Earth and climate", "Which local signs would you look for across seasons?", """
        Water cycle|Rock cycle|Plate tectonics|Weathering and erosion|Soil formation
        Monsoons|Cloud formation|Ocean currents|Greenhouse effect|Earthquakes
        Volcanoes|Glaciers|Coral reefs|Rainwater harvesting|Watersheds
        Groundwater|Wetlands|Atmospheric pressure|Climate zones|Fossils
    """)
    unit(science, "Space", "What evidence could help us learn about an object so far away?", """
        Solar system|Phases of the Moon|Solar eclipses|Lunar eclipses|Earth's rotation
        Seasons on Earth|Life cycle of stars|Black holes|Milky Way|Constellations
        Exoplanets|Asteroids|Comets|Planetary orbits|Artificial satellites
        Radio telescopes|Big Bang theory|Space stations|Northern lights|The rings of Saturn
    """)

    val society = DiscoveryGroup.Society
    unit(society, "Indian history", "Whose perspective would add something missing from this account?", """
        Indus Valley civilisation|Mauryan Empire|Ashoka|Gupta Empire|Sangam literature
        Chola dynasty|Delhi Sultanate|Mughal Empire|Vijayanagara Empire|Maratha Empire
        Bhakti movement|Indian freedom movement|Salt March|Swadeshi movement|Quit India movement
        Indian Renaissance|History of the Indian railways|Ancient Nalanda|Indian Ocean trade|Kalinga War
    """)
    unit(society, "World history", "What changed for ordinary people after this period?", """
        Ancient Egypt|Ancient Greece|Roman Empire|Mesopotamia|Silk Road
        Industrial Revolution|French Revolution|European Renaissance|Age of exploration|History of printing
        Ottoman Empire|Byzantine Empire|Mayan civilisation|Inca Empire|Ancient China
        Meiji Restoration|History of writing|History of agriculture|History of navigation|Decolonisation
    """)
    unit(society, "Indian geography", "How does geography shape the way people live and work here?", """
        Himalayas|Western Ghats|Eastern Ghats|Deccan Plateau|Thar Desert
        Ganga river basin|Brahmaputra river|Sundarbans|Andaman Islands|Lakshadweep
        Coastal plains of India|Black soil in India|Indian agriculture|Tea cultivation in India|Indian forests
        Chilika Lake|Indian national parks|Narmada river|Himalayan glaciers|Indian climate
    """)
    unit(society, "World geography", "How would the same feature look in a different part of the world?", """
        Amazon rainforest|Sahara Desert|Andes mountains|Great Barrier Reef|Antarctica
        Arctic Circle|Nile river|Pacific Ocean|Mediterranean climate|Great Lakes
        Latitude and longitude|Time zones|Map projections|Topographic maps|Population density
        Deltas and estuaries|Tropical grasslands|Tundra|Rain shadows|Urban geography
    """)
    unit(society, "Civics", "Who makes the decision, and how can people have a say?", """
        Indian Constitution|Fundamental rights in India|Fundamental duties in India|Parliament of India|Panchayati Raj
        Municipal government|Federalism in India|Separation of powers|Democracy|Indian electoral system
        History of universal suffrage|Constituent Assembly of India|Indian judiciary|Parliamentary debates|Public services
        United Nations|Local self government|Civil society|Rule of law|Indian constitutional amendments
    """)
    unit(society, "Economics and society", "What trade-off might two different households experience?", """
        Supply and demand|Opportunity cost|Inflation|Scarcity in economics|Division of labour
        Public goods|Gross domestic product|Economic growth|International trade|Labour markets
        Urbanisation|Rural development|Cooperatives|Social entrepreneurship|Population growth
        Sustainable development|Consumer behaviour|Circular economy|Economic inequality|Migration and cities
    """)

    val words = DiscoveryGroup.Words
    unit(words, "English grammar", "How would you use this in a question and in a reply?", """
        Parts of speech|Subject verb agreement|English articles|English prepositions|English tenses
        Active and passive voice|Direct and indirect speech|Relative clauses|Conditional sentences|English pronouns
        Phrasal verbs|English modals|Conjunctions|Adverbs of frequency|Comparative adjectives
        Gerunds and infinitives|Question tags|Countable nouns|English punctuation|Sentence fragments
    """)
    unit(words, "Writing", "How could you make the same point in half as many words?", """
        Paragraph writing|Essay structure|Persuasive writing|Descriptive writing|Narrative writing
        Writing a summary|Writing a book review|Writing a formal letter|Writing a report|Writing a speech
        Topic sentences|Thesis statements|Proofreading|Paraphrasing|Writing introductions
        Writing conclusions|Academic citations|Writing a bibliography|Transition words|Plain language writing
    """)
    unit(words, "Literature", "Which detail supports your interpretation of the passage?", """
        Metaphors|Similes|Personification|Alliteration|Symbolism in literature
        Irony in literature|Foreshadowing|Character development|Narrative voice|Plot structure
        Poetry analysis|Rhyme schemes|Sonnets|Haiku|Blank verse
        Dramatic monologue|Unreliable narrators|Literary themes|Indian folktales|Myths and legends
    """)
    unit(words, "Speaking", "What might a listener ask you to explain more clearly?", """
        Public speaking|Group discussion|Debate skills|Impromptu speaking|Speech delivery
        English pronunciation|Word stress in English|English intonation|Active listening|Asking open questions
        Storytelling techniques|Speaking with confidence|Presentation skills|Reading aloud|Giving constructive feedback
        Job interview practice|Introducing yourself in English|Small talk in English|Explaining technical ideas|Speaking on the telephone
    """)
    unit(words, "Vocabulary and reading", "What clue lets you work out the meaning without looking it up?", """
        English idioms|English synonyms|English antonyms|Homophones|Homonyms
        English prefixes|English suffixes|Word roots|English collocations|Compound words
        Reading comprehension|Context clues|Skimming and scanning|Making inferences|Identifying the main idea
        Reading fluency|Critical reading|Reading an argument|Text structure|Fact and opinion
    """)
    unit(words, "Hindi language", "Can you write one everyday sentence and explain the words you chose?", """
        Hindi alphabet|Hindi matras|Hindi nouns|Hindi pronouns|Hindi adjectives
        Hindi verbs|Hindi tenses|Hindi gender rules|Hindi plurals|Hindi sentence structure
        Hindi idioms|Hindi proverbs|Hindi synonyms|Hindi antonyms|Hindi compound words
        Hindi letter writing|Hindi essay writing|Hindi poetry|Hindi reading comprehension|Hindi conversation practice
    """)

    val tech = DiscoveryGroup.Tech
    unit(tech, "Phone and computer basics", "What would you point to first when helping someone try this?", """
        Android home screen|Android notification settings|Android accessibility|Android captions|Android keyboard settings
        Android photo albums|Android file manager|Android split screen|Google Calendar basics|Google Maps offline maps
        Mouse and keyboard basics|Touchpad gestures|Keyboard shortcuts|Organising computer files|Cloud storage basics
        Video calling basics|Email organisation|Printing a document|Scanning documents|PDF annotation
    """)
    unit(tech, "Python", "What input could you change to check whether the example still works?", """
        Python variables|Python lists|Python dictionaries|Python loops|Python functions
        Python tuples|Python sets|Python strings|Python conditionals|Python list comprehensions
        Python classes|Python iterators|Python generators|Python exceptions|Python modules
        Python file handling|Python unit testing|Python virtual environments|Python type hints|Python data classes
    """)
    unit(tech, "Web design", "How would this behave on a small screen or without a mouse?", """
        HTML elements|Semantic HTML|HTML forms|HTML tables|Image alt text
        CSS selectors|CSS box model|CSS flexbox|CSS grid|CSS media queries
        Responsive typography|Responsive images|Web accessibility|CSS transitions|CSS animations
        JavaScript arrays|JavaScript functions|JavaScript events|Document object model|JavaScript promises
    """)
    unit(tech, "Data and AI", "How would you tell if the result was useful on a different example?", """
        Data visualisation|Cleaning data|Data types|Exploratory data analysis|Data modelling
        Machine learning|Supervised learning|Unsupervised learning|Decision trees|Clustering algorithms
        Neural networks|Model evaluation|Training and test data|Overfitting|Feature engineering
        Natural language processing|Computer vision|Speech recognition|Machine translation|Responsible AI
    """)
    unit(tech, "Computer science", "Which trade-off changes as the amount of data grows?", """
        Sorting algorithms|Binary search|Linked lists|Stacks and queues|Tree traversal
        Graph traversal|Recursion|Dynamic programming|Algorithm complexity|Object oriented programming
        Database design|SQL joins|SQL aggregation|Relational databases|Operating systems
        Computer memory|Computer networks|Distributed systems|Version control|Software testing
    """)
    unit(tech, "Office skills", "What would save you time the next time you prepare this document?", """
        Spreadsheet formulas|Spreadsheet cell references|Pivot tables|Spreadsheet charts|Spreadsheet data validation
        Conditional formatting|Excel lookup functions|Google Sheets filters|Google Sheets formulas|Spreadsheet templates
        Word processing basics|Document styles|Tables of contents|Page numbering|Collaborative editing
        Slide layouts|Presentation charts|Speaker notes|Slide transitions|Accessible presentations
    """)

    val arts = DiscoveryGroup.Arts
    unit(arts, "Photography", "What changes if you adjust just one part of the composition?", """
        Smartphone photography|Portrait photography|Landscape photography|Street photography|Macro photography
        Rule of thirds|Photographic exposure|Shutter speed|Camera aperture|Depth of field
        White balance|Natural light photography|Long exposure photography|Night photography|Product photography
        Photo composition|Photo cropping|Black and white photography|Photo colour correction|Visual storytelling
    """)
    unit(arts, "Video and audio", "How could you tell if the edit makes the story clearer?", """
        Video editing basics|Video storyboards|Camera movement|Video shot sizes|Continuity editing
        Match cuts|Jump cuts|Video transitions|Cutting on action|Video colour grading
        Video subtitles|Video export settings|Video frame rates|Sound design|Audio editing
        Audio synchronisation|Podcast production|Voice recording technique|Short film production|Documentary filmmaking
    """)
    unit(arts, "Drawing and painting", "Where could you simplify a shape without losing the subject?", """
        Pencil sketching|Contour drawing|Gesture drawing|Still life drawing|One point perspective
        Two point perspective|Drawing faces|Drawing hands|Figure proportions|Pencil shading
        Watercolour painting|Acrylic painting|Colour mixing|Landscape painting|Botanical illustration
        Charcoal drawing|Negative space drawing|Light and shadow drawing|Mandala drawing|Urban sketching
    """)
    unit(arts, "Design", "What would someone notice first and how could you change that?", """
        Graphic design basics|Colour theory|Typography|Visual hierarchy|Grid systems in design
        Logo design|Poster design|Layout design|Icon design|Infographic design
        User interface design|Interaction design|Design prototyping|Wireframing|Usability testing
        Accessible design|Book cover design|Packaging design|Motion graphics|Stop motion animation
    """)
    unit(arts, "Music fundamentals", "How could you demonstrate the pattern using only your hands and voice?", """
        Musical rhythm|Musical scales|Music notation|Time signatures|Musical intervals
        Chord theory|Ear training|Sight reading music|Vocal warmups|Singing in tune
        Guitar technique|Piano technique|Tabla basics|Hindustani classical music|Carnatic music
        Indian ragas|Tala in Indian music|Music production basics|Musical improvisation|Indian folk instruments
    """)
    unit(arts, "Crafts", "What materials could you reuse for a small first attempt?", """
        Paper folding|Paper quilling|Paper weaving|Bookbinding|Card making
        Hand embroidery|Basic sewing|Knitting basics|Crochet basics|Fabric painting
        Clay modelling|Pottery basics|Block printing|Basket weaving|Macrame
        Paper collage|Paper flowers|Rangoli design|Warli painting|Madhubani painting
    """)

    val life = DiscoveryGroup.Life
    unit(life, "Gardening", "How would you adapt the idea for a balcony with little space?", """
        Balcony gardening|Container gardening|Indoor plants|Kitchen gardens|Herb gardening
        Composting at home|Potting soil|Seed germination|Mulching|Plant pruning
        Watering indoor plants|Vertical gardening|Raised garden beds|Seasonal vegetables|Native garden plants
        Butterfly gardens|Terrace gardening|Growing tomatoes|Growing mint|Growing marigolds
    """)
    unit(life, "Home organisation", "Which small change would make this easier to maintain next week?", """
        Decluttering a room|Organising a wardrobe|Small kitchen storage|Organising bookshelves|Organising a desk
        Small space organisation|Folding clothes|Labelled storage|Reusing containers|Organising paperwork
        Family chore charts|Weekly home routines|Sorting household waste|Recycling at home|Reducing plastic waste
        Saving water at home|Home energy conservation|Organising family photos|Keeping a household inventory|Moving house planning
    """)
    unit(life, "Kitchen skills", "Which part could you prepare ahead for a quieter morning?", """
        Weekly meal planning|Shopping list planning|Lunch box ideas|Seasonal cooking|Reducing food waste
        Cooking measurements|Reading a recipe|Cooking rice|Making dal|Making roti
        Making idli|Making dosa|Making poha|Making upma|Preparing chutney
        Vegetarian soups|Indian vegetable curries|Baking basics|Bread making|Making tea
    """)
    unit(life, "Travel and outdoors", "How could you adapt this plan if a connection or booking changes?", """
        Packing light|Planning a train journey|Reading a bus timetable|Using a metro map|Planning a day trip
        Travel photography|Keeping a travel journal|Planning a walking tour|Travelling with children|Accessible travel
        Train travel in India|Indian hill stations|Indian heritage sites|Indian museums|National parks in India
        Birdwatching basics|Nature journaling|Reading a trail map|Compass navigation|Weather map reading
    """)
    unit(life, "Learning habits", "How will you know what helped you learn and what only felt busy?", """
        Study planning|Spaced repetition|Active recall|Mind mapping|Cornell notes
        Revision timetables|Exam preparation|Note taking|Making flashcards|Practising past papers
        Time blocking|Managing distractions|Breaking down tasks|Prioritising tasks|Building a reading habit
        Learning through projects|Studying in groups|Peer learning|Learning from feedback|Goal setting
    """)
    unit(life, "People and work", "How might you adjust the same approach for someone new to it?", """
        Team communication|Giving presentations online|Taking meeting notes|Writing an agenda|Planning a workshop
        Running a book club|Community volunteering|Organising a family gathering|Recording family history|Teaching older adults technology
        Conflict resolution|Mentoring beginners|Working in a team|Giving a thank you speech|Asking for feedback
        Career exploration|Resume writing|Building a portfolio|Writing a cover letter|Preparing for a first job
    """)
}
