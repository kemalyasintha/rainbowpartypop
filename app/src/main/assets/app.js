const get = id => document.getElementById(id);
const nameInput = get('guest-name');
const nameError = get('name-error');
const adminViews = ['login', 'admin', 'editor'];
const views = ['home', 'gallery', 'success', 'requests', ...adminViews];
const categories = ['Face painting', 'Balloons'];
let current = 'home';
let beforeRequests = 'home';
let category;

function show(view) {
  if (adminViews.includes(current) && !adminViews.includes(view)) Designs.lock();
  if (view === 'home') renderHome();
  current = view;
  views.forEach(item => { get(item + '-view').hidden = item !== view; });
  get('requests').hidden = view === 'requests' || adminViews.includes(view);
  window.scrollTo(0, 0);
}

function goBack() {
  if (current === 'home') return false;
  if (current === 'editor') {
    Designs.discardPhoto();
    renderAdmin();
  } else {
    show(current === 'requests' ? beforeRequests : 'home');
  }
  return true;
}

function card(title, image, type, action) {
  const button = document.createElement('button');
  button.type = 'button';
  button.className = 'card ' + type;
  const thumbnail = image ? document.createElement('img') : document.createElement('div');
  if (image) {
    thumbnail.src = image;
    thumbnail.alt = '';
  } else {
    thumbnail.className = 'category-placeholder';
    thumbnail.textContent = title === 'Balloons' ? '🎈' : '🎨';
    thumbnail.setAttribute('aria-hidden', 'true');
  }
  const label = document.createElement('span');
  label.textContent = title;
  button.append(thumbnail, label);
  button.addEventListener('click', action);
  return button;
}

function showGallery(selection) {
  category = selection;
  get('category-title').textContent = selection;
  const designs = readDesigns();
  const matches = designs ? designs.filter(design => design.category === selection) : [];
  get('gallery-empty').hidden = matches.length > 0;
  get('gallery-empty').textContent = designs ? 'No designs are available in this category yet.' : 'Could not load designs.';
  get('designs').replaceChildren(...matches.map(design =>
    card(design.name, designPhoto(design), 'design', () => submit(design.name))
  ));
  clearNameError();
  show('gallery');
}

function clearNameError() {
  nameError.hidden = true;
  nameInput.removeAttribute('aria-invalid');
}

function submit(design) {
  if (current !== 'gallery') return;
  const name = nameInput.value.trim();
  if (!name) {
    nameError.textContent = 'Enter your first name, then tap your design.';
    nameError.hidden = false;
    nameInput.setAttribute('aria-invalid', 'true');
    nameInput.focus();
    return;
  }
  try {
    if (!Party.save(name, design, category)) throw new Error('Save failed');
  } catch {
    nameError.textContent = 'Could not save your request. Please try tapping your design again.';
    nameError.hidden = false;
    return;
  }
  nameInput.blur();
  nameInput.value = '';
  clearNameError();
  get('receipt').textContent = name + ', you picked ' + design + '!';
  show('success');
}

function renderRequests() {
  const error = get('queue-error');
  error.hidden = true;
  get('clear').hidden = true;
  get('empty').hidden = true;
  get('queue').replaceChildren();
  try {
    const requests = JSON.parse(Party.list());
    get('clear').hidden = requests.length === 0;
    get('empty').hidden = requests.length > 0;
    get('queue').replaceChildren(...requests.map(request => {
      const item = document.createElement('li');
      const guest = document.createElement('strong');
      guest.textContent = request.name;
      const details = document.createElement('span');
      details.className = 'details';
      details.textContent = request.category + ' · ' + request.design;
      item.append(guest, details);
      return item;
    }));
  } catch {
    error.textContent = 'Could not load saved requests.';
    error.hidden = false;
  }
}

function readDesigns() {
  try {
    return JSON.parse(Designs.list());
  } catch {
    return null;
  }
}

function designPhoto(design) {
  return design.asset ? 'designs/' + design.asset + '.jpg' : Designs.photo(design.id);
}

function renderHome() {
  const designs = readDesigns() || [];
  get('categories').replaceChildren(...categories.map(selection => {
    const first = designs.find(design => design.category === selection);
    return card(selection, first ? designPhoto(first) : '', 'category', () => showGallery(selection));
  }));
}

renderHome();
get('home').addEventListener('click', () => show('home'));
get('requests').addEventListener('click', () => {
  beforeRequests = current;
  renderRequests();
  show('requests');
});
get('clear').addEventListener('click', () => {
  if (!window.confirm('Delete all saved requests?')) return;
  try {
    if (!Party.clear()) throw new Error('Clear failed');
    renderRequests();
  } catch {
    const error = get('queue-error');
    error.textContent = 'Could not clear the list. Please try again.';
    error.hidden = false;
  }
});
document.querySelectorAll('[data-back]').forEach(button => button.addEventListener('click', goBack));
nameInput.addEventListener('input', clearNameError);
