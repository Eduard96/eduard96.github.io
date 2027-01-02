const pl = (n, a, b, c) => { const d = n % 10, h = n % 100; return d === 1 && h !== 11 ? a : d > 1 && d < 5 && (h < 12 || h > 14) ? b : c }
const D = {
hy: { feed: 'Գլխավոր', things: 'Բաներ', people: 'Մարդիկ', me: 'Ես', write: 'Գրել',
 h1: 'Նույն աշխարհը։', h2: 'Ուրիշ հայացք։', hp: 'Պատմիր, թե ինչպես ես դու տեսնում այն, ինչ բոլորը վաղուց գիտեն։',
 empty: 'Սկսիր սովորական մի բանից', emptyP: 'Ընտրիր բառ և գրիր, թե ինչպես ես այն տեսնում դու։', seeds: ['Անձրև', 'Հաց', 'Լռություն', 'Բակ', 'Մետրո', 'Քար'],
 aboutL: 'Ինչի մասին է', aboutP: 'Անձրև, հաց, լռություն…', titleP: 'Վերնագիր', bodyP: 'Գրիր քո բառերով…', capP: 'Նկարի մասին (եթե ուզում ես)',
 pic: 'Նկար', head: 'Ենթավերնագիր', quote: 'Մեջբերում', publish: 'Հրապարակել', saved: 'Սևագիրը պահված է', needT: 'Ավելացրու վերնագիր', needA: 'Գրիր, թե ինչի մասին է', needB: 'Գրիր գոնե մի քանի բառ', long: 'Տեքստը երկար է, կրճատիր մի փոքր',
 views: n => n + ' հայացք', others: 'Ուրիշ հայացքներ այս մասին', mine: 'Գրել իմ հայացքը', react: 'Հիմա ուրիշ կերպ եմ տեսնում', share: 'Կիսվել', copied: 'Հղումը պատճենված է', copiedK: 'Բանալին պատճենված է',
 peers: n => n ? n + ' հոգի կապի մեջ' : 'Փնտրում եմ մարդկանց', local: 'Առայժմ միայն քո հեռախոսում է։ Կտարածվի, երբ կապ լինի։', pubd: 'Հրապարակված է',
 edit: 'Խմբագրել', del: 'Ջնջել', delQ: 'Ջնջե՞լ այս պատմությունը', delP: 'Մյուս հեռախոսներն այն կհեռացնեն, երբ կապի մեջ լինեն։', hide: 'Թաքցնել պատմությունը', mute: 'Թաքցնել հեղինակին', cancel: 'Չեղարկել', more: 'Ավելին', back: 'Հետ',
 name: 'Անուն', bio: 'Քո մասին, մի նախադասությամբ', save: 'Պահել', savedP: 'Պահված է', who: 'Ինչպե՞ս ստորագրել', anon: 'Անանուն', myS: 'Իմ պատմությունները', drafts: 'Սևագրեր', lang: 'Լեզու', untitled: 'Անվերնագիր',
 key: 'Քո բանալին', keyP: 'Բանալին քո ստորագրությունն է։ Պահիր այն ապահով տեղում. դրանով կմտնես ուրիշ հեռախոսից։ Ով ունի այն, կարող է գրել քո անունից։', keyC: 'Պատճենել բանալին', keyI: 'Մտնել իմ բանալիով', keyPh: 'nsec1…', keyBad: 'Բանալին սկսվում է nsec1-ով, ստուգիր այն', keyW: 'Այս հեռախոսի ներկայիս բանալին կփոխարինվի։ Նախ պատճենիր այն, եթե այդ անունով գրել ես։', go: 'Շարունակել',
 how: 'Ինչպես է դա աշխատում', howP: 'Պատմությունները հեռախոսից հեռախոս են անցնում ուղիղ, իսկ տեքստն ու փոքր նկարները սպասում են բաց հանգույցներում, մինչև ընթերցողը գա։ Ինչ հրապարակում ես, բաց է բոլորի համար, և պատճենները մնում են ուրիշների մոտ։ Կապի պահին հեռախոսները տեսնում են իրար IP հասցեն։', showH: 'Ցույց տալ թաքցվածները',
 find: 'Փնտրում եմ այս պատմությունը մարդկանց մոտ…', noneP: 'Հեղինակները կհայտնվեն այստեղ առաջին պատմությունների հետ։', noneT: 'Բաները կհայտնվեն այստեղ առաջին պատմությունների հետ։', ios: 'Տեղադրիր iPhone-ում՝ «Կիսվել» → «Ավելացնել հիմնական էկրանին»։', wait: 'Նկարը գալիս է…' },
ru: { feed: 'Истории', things: 'Вещи', people: 'Люди', me: 'Я', write: 'Написать',
 h1: 'Мир один.', h2: 'Взгляды разные.', hp: 'Расскажи, каким ты видишь то, что все давно знают.',
 empty: 'Начни с обычной вещи', emptyP: 'Выбери слово и напиши, каким его видишь ты.', seeds: ['Дождь', 'Хлеб', 'Тишина', 'Двор', 'Метро', 'Камень'],
 aboutL: 'О чём', aboutP: 'Дождь, хлеб, тишина…', titleP: 'Заголовок', bodyP: 'Пиши своими словами…', capP: 'Подпись к картинке, по желанию',
 pic: 'Картинка', head: 'Подзаголовок', quote: 'Цитата', publish: 'Опубликовать', saved: 'Черновик сохранён', needT: 'Добавь заголовок', needA: 'Напиши, о чём это', needB: 'Напиши хотя бы несколько слов', long: 'Текст длинный, сократи немного',
 views: n => n + ' ' + pl(n, 'взгляд', 'взгляда', 'взглядов'), others: 'Другие взгляды на это', mine: 'Написать свой взгляд', react: 'Теперь вижу иначе', share: 'Поделиться', copied: 'Ссылка скопирована', copiedK: 'Ключ скопирован',
 peers: n => n ? n + ' на связи' : 'Ищу людей', local: 'Пока только на твоём телефоне. Разойдётся, когда появится связь.', pubd: 'Опубликовано',
 edit: 'Изменить', del: 'Удалить', delQ: 'Удалить эту историю?', delP: 'Другие телефоны уберут её, когда выйдут на связь.', hide: 'Скрыть историю', mute: 'Скрыть автора', cancel: 'Отмена', more: 'Ещё', back: 'Назад',
 name: 'Имя', bio: 'О себе одной фразой', save: 'Сохранить', savedP: 'Сохранено', who: 'Как подписать?', anon: 'Без имени', myS: 'Мои истории', drafts: 'Черновики', lang: 'Язык', untitled: 'Без заголовка',
 key: 'Твой ключ', keyP: 'Ключ — это твоя подпись. Сохрани его в надёжном месте: с ним ты войдёшь с другого телефона. Кто владеет ключом, может писать от твоего имени.', keyC: 'Скопировать ключ', keyI: 'Войти со своим ключом', keyPh: 'nsec1…', keyBad: 'Ключ начинается с nsec1, проверь его', keyW: 'Нынешний ключ этого телефона будет заменён. Сначала скопируй его, если уже писал под ним.', go: 'Продолжить',
 how: 'Как это работает', howP: 'Истории идут с телефона на телефон напрямую, а текст и уменьшенные картинки ждут читателя на открытых узлах. Всё опубликованное видно всем, и копии остаются у других людей. Во время связи телефоны видят IP-адреса друг друга.', showH: 'Вернуть скрытое',
 find: 'Ищу эту историю у людей…', noneP: 'Авторы появятся здесь вместе с первыми историями.', noneT: 'Вещи появятся здесь вместе с первыми историями.', ios: 'Установи на iPhone: «Поделиться» → «На экран „Домой“».', wait: 'Картинка в пути…' },
en: { feed: 'Stories', things: 'Things', people: 'People', me: 'Me', write: 'Write',
 h1: 'Same world.', h2: 'Different perspectives.', hp: 'Share your unique experience of what everyone already knows.',
 empty: 'Start with an ordinary thing', emptyP: 'Pick a word and write how you see it.', seeds: ['Rain', 'Bread', 'Silence', 'Backyard', 'Metro', 'Stone'],
 aboutL: 'About', aboutP: 'Rain, bread, silence…', titleP: 'Title', bodyP: 'Write in your own words…', capP: 'Caption, if you like',
 pic: 'Picture', head: 'Subheading', quote: 'Quote', publish: 'Publish', saved: 'Draft saved', needT: 'Add a title', needA: 'Say what it is about', needB: 'Write at least a few words', long: 'The text is long, trim it a little',
 views: n => n + (n === 1 ? ' view' : ' views'), others: 'Other views on this', mine: 'Write my own view', react: 'Now I see it differently', share: 'Share', copied: 'Link copied', copiedK: 'Key copied',
 peers: n => n ? n + ' connected' : 'Looking for people', local: 'Only on your phone so far. It will spread once you are connected.', pubd: 'Published',
 edit: 'Edit', del: 'Delete', delQ: 'Delete this story?', delP: 'Other phones will remove it when they connect.', hide: 'Hide story', mute: 'Hide author', cancel: 'Cancel', more: 'More', back: 'Back',
 name: 'Name', bio: 'About you, in one line', save: 'Save', savedP: 'Saved', who: 'How should we sign it?', anon: 'Unnamed', myS: 'My stories', drafts: 'Drafts', lang: 'Language', untitled: 'Untitled',
 key: 'Your key', keyP: 'The key is your signature. Keep it somewhere safe: it lets you sign in from another phone. Anyone who has it can write as you.', keyC: 'Copy key', keyI: 'Sign in with my key', keyPh: 'nsec1…', keyBad: 'The key starts with nsec1, please check it', keyW: 'This phone’s current key will be replaced. Copy it first if you have written with it.', go: 'Continue',
 how: 'How it works', howP: 'Stories travel directly from phone to phone, while text and small pictures wait for readers on open relays. Everything you publish is public, and copies stay with other people. While connected, phones see each other’s IP address.', showH: 'Bring back hidden',
 find: 'Looking for this story among people…', noneP: 'Authors will appear here with the first stories.', noneT: 'Things will appear here with the first stories.', ios: 'Install on iPhone: Share → Add to Home Screen.', wait: 'Picture on its way…' }
}
export const LANGS = { hy: 'Հայերեն', ru: 'Русский', en: 'English' }
export let lang = 'en'
export const setLang = l => { lang = D[l] ? l : 'en'; document.documentElement.lang = lang }
export const t = (k, ...a) => { const v = D[lang][k]; return typeof v === 'function' ? v(...a) : v }
