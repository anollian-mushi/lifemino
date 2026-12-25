"""Chooses short, sourced, uplifting quotations for each topic from the output of extract.py.

usage: python3 select.py people.jsonl candidates_folder
Nothing is written by hand: every text and source comes from Wikiquote.
"""
import collections, json, os, re, sys

# The first topic that fits a person's categories is theirs.
TOPICS = [
 ("sport", r"explorers|aviators|astronauts|cosmonauts|mountain climbers|sailors|adventurers|polar|athletes|players? from|\bplayers\b|boxers|boxing|coaches|swimmers|cyclists|runners|gymnasts|racing drivers|skaters|wrestlers|golfers|olympi|martial artists|sportspeople|mountaineers|cricketers|sprinters|marathon|footballers|tennis|basketball|baseball|rugby|track and field|sports|figure skat|chess|racing|judoka|karate|surfers|snowboard|skiers|volleyball|golf"),
 ("tech", r"inventors|\bengineers\b|computer (scientists|pioneers|programmers|specialists)|programmers|software (engineers|developers)|hackers|technology (executives|entrepreneurs|businesspeople)|video game (designers|developers)|computer hardware|internet pioneers|artificial intelligence researchers|cyberneticists|futurologists|futurists|apple inc|microsoft|google people|turing award|information theorists|web developers|free software|cryptographers|roboticists|electronics engineers|electrical engineers|internet entrepreneurs|people in information technology|web designers|science and technology studies|technology writers|systems scientists|human–computer|human-computer|data scientists|spacex|tesla|amazon|facebook|venture capitalists"),
 ("business", r"businesspeople|businesswomen|businessmen|entrepreneurs|chief executive|business theorists|management consultants|investors|industrialists|bankers|marketing|advertising|economists|motivational (speakers|writers)|self-help|financiers|philanthropists"),
 ("science", r"physicists|chemists|biologists|astronom|mathematicians|scientists|physicians|naturalists|botanists|zoologists|geologists|nobel laureates in (phys|chem|med)|psychologists|neuro|surgeons|statisticians"),
 ("film", r"film directors|film producers|screenwriters|\bactors\b|\bactresses\b|filmmakers|animators|comedians|television (producers|presenters|personalities)|theatre directors|cinematograph"),
 ("leaders", r"presidents of|prime ministers|nobel peace|civil rights activists|anti-apartheid|human rights activists|women's rights activists|abolitionists|politicians from|statesmen|suffrag|activists from|social activists|diplomats|environmentalists|founding fathers|monarchs|generals"),
 ("artists", r"painters|sculptors|artists|architects|composers|musicians|singers|songwriters|photographers|dancers|choreographers|pianists|violinists|conductors|designers|guitarists|rappers"),
 ("philosophers", r"philosophers|stoic|sages|confucian|taoist|moralists|essayists from (france|the roman|rome)"),
 ("writers", r"novelists|poets|authors|essayists|short story writers|playwrights|writers|journalists|dramatists|educators"),
]
ORDER_FIRST = {  # People who are known above all for one thing, although their categories say several.
 "philosophers": "Aristotle|Plato|Socrates|Marcus Aurelius|Seneca the Younger|Epictetus|Confucius|Laozi|Baruch Spinoza|Immanuel Kant|René Descartes|Blaise Pascal|Michel de Montaigne|Cicero|Søren Kierkegaard|William James|John Stuart Mill|Bertrand Russell|Ralph Waldo Emerson|Henry David Thoreau|Simone Weil|Francis Bacon|Voltaire|Jean-Jacques Rousseau|Arthur Schopenhauer|Friedrich Nietzsche|John Locke|David Hume|Alfred North Whitehead|Karl Popper|Hannah Arendt|Albert Camus|Democritus|Heraclitus|Epicurus|Plutarch|Mencius|Zhuangzi|John Dewey|Simone de Beauvoir|José Ortega y Gasset|Eric Hoffer|Alan Watts|Jiddu Krishnamurti|Boethius|Pythagoras|Gottfried Leibniz|Henri Bergson|Martin Buber|Adam Smith|Bernard Williams|Iris Murdoch|Kwame Anthony Appiah|Mary Midgley|Daniel Dennett|George Santayana|Johann Gottlieb Fichte|Joseph Joubert|François de La Rochefoucauld|Jean de La Bruyère|Luc de Clapiers, Marquis de Vauvenargues|Baltasar Gracián|Nicolas Chamfort|Publilius Syrus|Lucretius|Diogenes of Sinope|Henri-Frédéric Amiel",
 "tech": "Thomas Edison|Thomas Alva Edison|Nikola Tesla|Benjamin Franklin|Leonardo da Vinci|Alexander Graham Bell|George Washington Carver|Buckminster Fuller|Orville Wright|Wilbur Wright|Henry Ford|Guglielmo Marconi|Charles Babbage|Charles F. Kettering|James Dyson|Dean Kamen|Edwin Land|Steve Jobs|Bill Gates|Elon Musk|Jeff Bezos|Larry Page|Sergey Brin|Mark Zuckerberg|Tim Cook|Satya Nadella|Sundar Pichai|Steve Wozniak|Linus Torvalds|Tim Berners-Lee|Alan Kay|Grace Hopper|Paul Graham|Donald Knuth|Alan Turing|Ada Lovelace|Jack Dorsey|Reid Hoffman|Marc Andreessen|Sheryl Sandberg|Andrew Grove|Gordon Moore|Ray Kurzweil|Jaron Lanier|Vint Cerf|Aaron Swartz|Jensen Huang|Sam Altman|Peter Thiel|Paul Allen|Larry Ellison|Marissa Mayer|Susan Kare|Guido van Rossum|Edsger W. Dijkstra|Norbert Wiener|Marvin Minsky|Douglas Engelbart|John McCarthy (computer scientist)|Richard Hamming|Fred Brooks|Seymour Papert|Joseph Weizenbaum|Nicholas Negroponte|Kevin Kelly (editor)|Stewart Brand|Tim O'Reilly|Eric S. Raymond|Shigeru Miyamoto|Hideo Kojima|John Carmack|Claude Shannon|Howard H. Aiken|J. C. R. Licklider|Vannevar Bush|Ted Nelson|Esther Dyson|Mitch Kapor|Danny Hillis|Bill Joy|Bjarne Stroustrup|Kent Beck|Martin Fowler (software engineer)|Ward Cunningham|Ken Thompson|Rob Pike|Dennis Ritchie|Brian Kernighan|Alan Perlis|Niklaus Wirth|Tony Hoare|Fei-Fei Li|Geoffrey Hinton|Demis Hassabis|Andrew Ng|Jimmy Wales|Biz Stone|Evan Williams (Internet entrepreneur)|Meg Whitman|Eric Schmidt|Michael Dell|David Packard|Thomas J. Watson|Ginni Rometty|Jack Ma|Masayoshi Son|N. R. Narayana Murthy|Azim Premji",
 "science": "Albert Einstein|Isaac Newton|Marie Curie|Galileo Galilei|Charles Darwin|Louis Pasteur|Richard Feynman|Carl Sagan|Stephen Hawking|Jane Goodall|Niels Bohr|Michael Faraday|Rachel Carson|Katherine Johnson|Jonas Salk|Albert Schweitzer|Neil deGrasse Tyson|Freeman Dyson|Isaac Asimov|Johannes Kepler|Viktor Frankl|Carl Jung|Alfred Adler",
 "business": "Warren Buffett|Andrew Carnegie|John D. Rockefeller|Walt Disney|Peter Drucker|Dale Carnegie|Napoleon Hill|Zig Ziglar|Stephen Covey|Jim Rohn|Richard Branson|Oprah Winfrey|Sam Walton|Jack Welch|Estée Lauder|Mary Kay Ash|Howard Schultz|Phil Knight|Charlie Munger|Ray Kroc|Konosuke Matsushita|Soichiro Honda|Akio Morita|David Ogilvy (businessman)|W. Edwards Deming|Ray Dalio|Seth Godin|Simon Sinek|Tony Robbins|Aliko Dangote|Strive Masiyiwa|Muhammad Yunus|Anita Roddick|Conrad Hilton|Harvey S. Firestone|Charles M. Schwab|J. C. Penney|Madam C. J. Walker|Coco Chanel|Earl Nightingale|Tom Peters|Jim Collins",
 "leaders": "Abraham Lincoln|George Washington|Nelson Mandela|Mahatma Gandhi|Martin Luther King, Jr.|Winston Churchill|Theodore Roosevelt|Franklin D. Roosevelt|John F. Kennedy|Eleanor Roosevelt|Frederick Douglass|Barack Obama|Booker T. Washington|Dag Hammarskjöld|Kofi Annan|Malala Yousafzai|Desmond Tutu|Rosa Parks|Susan B. Anthony|Harriet Tubman|Helen Keller|Vaclav Havel|Václav Havel|Julius Nyerere|Wangari Maathai|Ellen Johnson Sirleaf|Cesar Chavez|Lech Wałęsa|Aung San Suu Kyi|Dwight D. Eisenhower|Thomas Jefferson|Harry S. Truman|Jimmy Carter|Florence Nightingale|Elizabeth II|Golda Meir|Indira Gandhi|A. P. J. Abdul Kalam|Colin Powell",
 "sport": "Neil Armstrong|Buzz Aldrin|Amelia Earhart|Charles Lindbergh|Antoine de Saint-Exupéry|Edmund Hillary|Tenzing Norgay|Ernest Shackleton|Roald Amundsen|Robert Falcon Scott|Fridtjof Nansen|Jacques-Yves Cousteau|Thor Heyerdahl|Yuri Gagarin|Mae Jemison|Christa McAuliffe|Sally Ride|Muhammad Ali|Michael Jordan|John Wooden|Vince Lombardi|Pelé|Serena Williams|Billie Jean King|Jesse Owens|Wilma Rudolph|Roger Bannister|Eliud Kipchoge|Haile Gebrselassie|Usain Bolt|Arthur Ashe|Kobe Bryant|LeBron James|Phil Jackson|Babe Ruth|Yogi Berra|Wayne Gretzky|Lou Holtz|Simone Biles|Roger Federer|Rafael Nadal|Garry Kasparov|John Muir|Reinhold Messner|Bruce Lee|Morihei Ueshiba|Arnold Schwarzenegger|Pierre de Coubertin",
 "film": "Walt Disney|Charlie Chaplin|Steven Spielberg|George Lucas|Martin Scorsese|Akira Kurosawa|Ingmar Bergman|Federico Fellini|Alfred Hitchcock|Orson Welles|Stanley Kubrick|Hayao Miyazaki|Audrey Hepburn|Robin Williams|Morgan Freeman|Denzel Washington|Viola Davis|Meryl Streep|Tyler Perry|Spike Lee|Christopher Nolan|James Cameron|Ava DuVernay|Lupita Nyong'o|Katharine Hepburn|Fred Rogers|Jim Henson|Will Smith|Ousmane Sembène|Satyajit Ray|David Lynch|Francis Ford Coppola|Sidney Poitier|Andrei Tarkovsky|Jean Renoir|François Truffaut|Robert Bresson|Wim Wenders|Werner Herzog|Agnès Varda|Guillermo del Toro",
 "artists": "Ludwig van Beethoven|Wolfgang Amadeus Mozart|Johann Sebastian Bach|Vincent van Gogh|Pablo Picasso|Michelangelo|Bob Marley|Bob Dylan|John Lennon|Louis Armstrong|Miles Davis|Pablo Casals|Leonard Bernstein|Henri Matisse|Claude Monet|Georgia O'Keeffe|Frank Lloyd Wright|Auguste Rodin|Paul Cézanne|Paul Klee|Wassily Kandinsky|Marc Chagall|Eugène Delacroix|Duke Ellington|Beyoncé|Dolly Parton|Yehudi Menuhin|Ansel Adams|Martha Graham|Robert Henri",
}
FIRST = {name: topic for topic, names in reversed(ORDER_FIRST.items()) for name in names.split("|")}
AFRICA = re.compile(r"\b(Nigeria|South Africa|Kenya|Tanzania|Uganda|Ghana|Ethiopia|Rwanda|Zimbabwe|Zambia|Senegal|Cameroon|Botswana|Malawi|Mozambique|Angola|Somalia|Sudan|Liberia|Sierra Leone|Egypt|Morocco|Tunisia|Algeria|Namibia|Mali|Burkina Faso|Ivory Coast|Congo|Gambia|Burundi|Lesotho|Eswatini|Africa)\b")
PEOPLE = re.compile(r"births|deaths|people from|living people|\b(from|of)\b", re.I)
LEAVE_OUT_PEOPLE = re.compile(r"nazi|fascis|dictator|criminal|murder|terroris|pornograph|antisemit|white suprem|racis|sex offend|holocaust den|ku klux|genocid|assassin|war crim|mass shoot|serial kill|cult leader|occultist|satanis|conspiracy theor|holocaust perp|slave ?owner|segregation|far-right|neo-|convicted|mobster|gangster|drug lord", re.I)
LEAVE_OUT_NAMES = set("Donald Trump|Adolf Hitler|Joseph Stalin|Mao Zedong|Bill Cosby|Woody Allen|Harvey Weinstein|Kevin Spacey|Roman Polanski|R. Kelly|Kanye West|Andrew Tate|Jordan Peterson|Marquis de Sade|Aleister Crowley|Ayn Rand|Vladimir Lenin|Che Guevara|Fidel Castro|Robert Mugabe|Idi Amin|Muammar Gaddafi|Benito Mussolini|Osama bin Laden|Charles Manson|O. J. Simpson|Oscar Pistorius|Lance Armstrong|Mike Tyson|Sean Combs|Elizabeth Holmes|Sam Bankman-Fried|L. Ron Hubbard|Leni Riefenstahl|Henry Kissinger|Vladimir Putin|Ted Kaczynski|Marilyn Manson|Emil Cioran|Philipp Mainländer|Otto Weininger|Ernst Jünger|Martin Heidegger|Carl Schmitt|Julius Evola".split("|"))

GOOD = re.compile(r"\b(succe\w+|courag\w+|dreams?|hopes?|hopeful|persever\w+|persist\w*|determin\w+|effort\w*|achiev\w+|accomplish\w*|great(?:er|est|ness)?|excellen\w+|wisdom|wise(?:r|st)?|learn\w*|grow(?:th|ing|s)?|purpose|passion\w*|joy\w*|happ(?:y|iness|ier)|kind(?:ness|er)?|love[sd]?|loving|gratitude|grateful|thankful|patien\w+|disciplin\w+|believ\w+|faith|trust\w*|friend\w*|peace\w*|free(?:dom)?|creat\w+|imagin\w+|inspir\w+|curio\w+|discover\w*|explor\w+|invent\w*|innovat\w+|possib\w+|impossible|opportunit\w+|overcome\w*|obstacles?|fail(?:ure|ures|ed)?|mistakes?|try|trying|practice|practise|hard work|work(?:ing)? hard|goals?|vision|future|better|best|improve\w*|change\w*|strength\w*|strong(?:er)?|brave\w*|confiden\w+|character|virtue\w*|honest\w*|truth|integrity|humility|humble|compassion\w*|forgiv\w+|give|giving|serve|service|help(?:ing|ed|s)?|beaut\w+|wonder\w*|life|live|living|heart|soul|mind|self|begin\w*|start\w*|time|today|tomorrow|education|knowledge|think\w*|ideas?|simpl\w+|responsib\w+|lead(?:er|ers|ership)?|team\w*|win(?:ning|ner|ners)?|champion\w*|never give up|keep going|light)\b", re.I)
STRONG = re.compile(r"\b(succe\w+|courag\w+|dreams?|hopes?|persever\w+|persist\w*|determin\w+|achiev\w+|accomplish\w*|greatness|excellen\w+|wisdom|purpose|passion|joy|happiness|kindness|gratitude|patience|disciplin\w+|believe|imagin\w+|inspir\w+|curio\w+|discover\w*|innovat\w+|possib\w+|impossible|opportunit\w+|overcome|obstacles?|failure|goals?|vision|improve\w*|strength|brave\w*|confiden\w+|character|virtue|integrity|humility|compassion|forgiv\w+|never|always|everyone|every day|yourself|we must|you can|you must|learn\w*|create|love|life|friendship|better)\b", re.I)
BAD = re.compile(r"\b(kill\w*|murder\w*|rape\w*|suicid\w*|sex\w*|fuck\w*|shit\w*|damn\w*|hell|ass|asshole|bitch\w*|bastard\w*|crap|naked|nude|drug\w*|cocaine|heroin|drunk\w*|alcohol\w*|beer|whisk\w+|wine|cigar\w*|smok\w+|gun|guns|bomb\w*|war|wars|terror\w*|nazi\w*|hitler|stalin|jew\w*|muslim\w*|islam\w*|christian\w*|catholic\w*|protestant\w*|pope|church\w*|religio\w*|atheis\w*|bible|devil|satan|communis\w*|socialis\w*|capitalis\w*|marx\w*|fascis\w*|republican\w*|democrat\w*|liberals?|conservatives?|left-wing|right-wing|trump|obama|clinton|bush|putin|president|congress|senat\w+|parliament|election\w*|vote\w*|votes|voting|abortion|gay|homosexual\w*|lesbian\w*|transgender|racis\w*|negro\w*|nigg\w*|slave\w*|white people|black people|whites|blacks|race|races|stupid\w*|idiot\w*|fool\w*|moron\w*|hate[sd]?|hatred|hating|cruel\w*|corpse\w*|death|dead|die|dies|died|dying|grave|torture\w*|blood\w*|revenge|enem\w+|destroy\w*|disgust\w*|ugly|fat|cancer|disease\w*|sick|vomit\w*|prostitut\w*|adulter\w*|mistress\w*|virgin\w*|breasts?|wife|wives|husband\w*|marri\w+|divorc\w*|women|woman|girls?|females?|males?|feminis\w*|despair\w*|misery|miserable|hopeless\w*|meaningless|worthless|useless|absurd\w*|boring|bored|liar\w*|lies|lying|cheat\w*|steal\w*|stole\w*|thie\w+|crime\w*|criminal\w*|prison\w*|jail\w*|poison\w*|weapon\w*|nuclear|violen\w+|punish\w*|execut(?:ed|ion)|vulgar|sin|sins|sinner\w*|evil|tax|taxes|government\w*|lawyer\w*|police\w*|refugees?|immigra\w+|israel\w*|palestin\w*|iraq|iran|vietnam|afghan\w*|russia\w*|america|american|americans|england|english|british|french|german\w*|chinese|japanese|indians?|european?s?|god|gods|christ|jesus|lord|heaven|pray\w*|holy|divine|selfish\w*|greed\w*|jealous\w*|envy|ashamed|shame|vain|vanity|contempt\w*|despis\w*|savage\w*|barbar\w*|inferior\w*|primitive|tyran\w*|oppress\w*|slaughter\w*|massacre\w*|victims?|abuse\w*|harass\w*|corrupt\w*|bullshit|lousy|pathetic|ridiculous|nonsense|trouble|worst|worse|cannot be trusted|depress\w*|lonel\w*|starv\w*|meat|fetus|bloody|goddamn|pussy|dick|cock|gambl\w*|addict\w*|insane|crazy|mad|madness|lunatic\w*)\b", re.I)
CONTEXT = re.compile(r"\b(he|she|they|him|his|her|hers|their|them|this book|this film|this movie|my (?:father|mother|brother|sister|son|daughter|film|films|movie|movies|book|books|song|songs|album|show|character|career|company|manager|coach|agent|family|parents|kids|children|dad|mom|mum)|yesterday|last (?:year|week|night|month)|this year|here in|the show|the movie|the film|the album|the script|interview|chapter|copyright|percent|million|billion|hundred|thousand|dollars?|years ago|was born|when i was|i was|i had|i went|i did|i got|i played|i wrote|i've been|i'm not|i don't|i didn't|we were|we had|we did|told me|asked me|said to me|tonight|season|tournament|league|album|episode)\b", re.I)
ARCHAIC = re.compile(r"\b(thee|thou|thy|hath|doth|ye|'tis|’tis|whilst|wherein|thereof|unto|shalt|dost|hast|methinks|nay)\b", re.I)
ENGLISH = set("the of and to a in is that it you for be not are with as we have on what i your but can by do if who will one all or our from more when there than no must".split())
FOREIGN = re.compile(r"[^\x00-\x7F‘’“”–—…éèêëáàâäãåçñíìîïóòôöõøúùûüýÿšžćčłńśźżāīūŌō]")

def clean(t):
    t = t.strip().strip("*").strip()
    t = re.sub(r"\s*\[(?:\d+|citation needed|sic|note \d+)\]", "", t)
    if len(t) > 2 and t[0] in "\"“«" and t[-1] in "\"”»" and not re.search(r"[\"“”]", t[1:-1]): t = t[1:-1].strip()
    t = t.replace(" - ", " – ").replace("--", "—").replace("...", "…").replace("'", "’")
    t = re.sub(r'"([^"]*)"', r"“\1”", t)
    return re.sub(r"\s+([,.;:!?])", r"\1", t).strip()

# Where people talk mostly in interviews, a sentence may speak of their own work.
PERSONAL = re.compile(r"\b(this book|this film|yesterday|last (?:year|week|night|month)|here in|interview|chapter|copyright|percent|million|billion|dollars?|told me|asked me|said to me|tonight|league|album|episode|was born|my wife|he said|she said)\b", re.I)

def fine(t, faith=False, loose=False):
    n = len(t)
    if not 38 <= n <= (220 if loose else 190): return False
    if not re.match(r"[A-Z“]", t) or t[-1] not in ".!?”’": return False
    if t.count("“") != t.count("”") or t.count("(") != t.count(")") or re.search(r"[\[\]{}|=<>/\\@#*_~^]|https?|…|\d|:$|\bp\.|\bvol\b", t): return False
    if FOREIGN.search(t): return False
    words = re.findall(r"[A-Za-z’]+", t); low = [w.lower() for w in words]
    if len(words) < 7 or sum(w in ENGLISH for w in low) / len(words) < .25: return False
    if (PERSONAL if loose else CONTEXT).search(t) or ARCHAIC.search(t): return False
    bad = BAD.sub(lambda m: "" if faith and re.match(r"(?i)god|lord|christ|jesus|heaven|pray|holy|divine|church|religio|sin|evil|death|blood", m.group(0)) else "\0", t)
    if "\0" in bad: return False
    # Names in the middle of a sentence tie a quotation to an occasion.
    middle = [w for i, w in enumerate(re.findall(r"\S+", t)) if i and re.match(r"[A-Z][a-z]", w) and not re.search(r"[.!?:;”“—–]$", re.findall(r"\S+", t)[i - 1])]
    if any(w.strip(",.;:!?’”") not in ("I", "God", "Christ", "Lord", "Jesus") for w in middle): return False
    if t.count("?") and not re.search(r"\?.+[.!]$", t): return False
    if re.match(r"(?:And|But|So|Or|Because|Then|Also|However|Therefore|Thus|Hence|This|That|These|Those|It is this|Such|Here|There’s this|Well|Yes|No,|Yeah|Oh|Mr)\b", t): return False
    return True

def score(t, bold, source):
    s = 2.0 * len(set(m.lower() for m in STRONG.findall(t))) + .7 * len(set(m.lower() for m in GOOD.findall(t)))
    if bold: s += 3
    if source: s += 1
    n = len(t); s += 1.2 if 50 <= n <= 130 else 0
    if re.search(r"\b(you|your|yourself|we|us|our)\b", t, re.I): s += 1
    if re.match(r"I\b", t) or re.search(r"\b(I|me|my)\b", t): s -= 1.8
    if re.search(r"\b(not|no|nothing|none|cannot|can’t|don’t)\b", t, re.I): s -= .5
    return s

def topic(p):
    if p["title"] in FIRST: return FIRST[p["title"]]
    cats = " ; ".join(p["cats"])
    if not re.search(r"births|deaths|living people|\bpeople\b", cats, re.I): return None
    found = [(len([c for c in p["cats"] if re.search(rx, c, re.I)]), -i, name) for i, (name, rx) in enumerate(TOPICS)]
    n, _, name = max(found)
    return name if n else None

def source(q, year=True):
    s = re.split(r" \| ", q[1])[0] if q[1] else q[2].split(" / ")[-1]
    s = re.sub(r"https?://\S+", "", s).strip(" .;,:–-")
    return s[:110]

def main(path, folder):
    os.makedirs(folder, exist_ok=True)
    pool = collections.defaultdict(list); seen = set()
    for line in open(path):
        p = json.loads(line)
        if p["title"] in LEAVE_OUT_NAMES or LEAVE_OUT_PEOPLE.search(" ; ".join(p["cats"])): continue
        t = topic(p); faith = bool(re.search(r"\bsaints\b|theologians|clergy|popes|monks|mystics|priests|bishops|missionaries|rabbis|spiritual teachers|nuns|evangelists|hymnwriters|sufi", " ; ".join(p["cats"]), re.I)) and p["title"] not in FIRST
        africa = bool(AFRICA.search(" ; ".join(c for c in p["cats"] if re.search(r"from|people|of", c)))) and "births" in " ".join(p["cats"]) + "births"
        if not t and not faith and not africa: continue
        name = re.sub(r"\s*\(.*\)$", "", p["title"])
        rows = []
        for q in p["quotes"]:
            x = clean(q[0])
            if not fine(x, faith, not faith and t in ("tech", "sport", "business", "film")): continue
            src = source(q)
            if not src: continue
            key = re.sub(r"[^a-z]", "", x.lower())
            if key in seen: continue
            seen.add(key); rows.append((round(score(x, q[3], src), 2), x, name, src))
        rows.sort(reverse=True); fame = len(p["quotes"])
        for rank, r in enumerate(rows):
            entry = (r[0] - .12 * rank + min(2.0, fame / 60),) + r[1:]
            if africa: pool["africa"].append(entry)
            elif faith: pool["faith"].append(entry)
            elif t: pool[t].append(entry)
            if africa and t and p["title"] in FIRST: pool[t].append(entry)
    for t, rows in pool.items():
        rows.sort(reverse=True)
        with open(f"{folder}/{t}.tsv", "w") as f:
            for r in rows: f.write("\t".join([f"{r[0]:.2f}", *r[1:]]) + "\n")
        print(t, len(rows), "of", len({r[2] for r in rows}), "people;", sum(r[0] >= 7 for r in rows), "score 7+,", sum(r[0] >= 5 for r in rows), "score 5+")

if __name__ == "__main__": main(*sys.argv[1:3])
