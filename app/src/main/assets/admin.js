const pin = get('pin');
const confirmPin = get('confirm-pin');
const photoPreview = get('photo-preview');
let editingId = 0;

function showError(id, message = '') {
  const error = get(id);
  error.textContent = message;
  error.hidden = !message;
}

function openAdmin() {
  const hasPin = Designs.hasPin();
  get('login-form').reset();
  get('login-title').textContent = hasPin ? 'Admin login' : 'Set your admin PIN';
  get('login-help').textContent = hasPin
    ? 'Enter your PIN to manage designs.'
    : 'Create a 4- to 8-digit PIN and keep it somewhere safe.';
  get('confirm-label').hidden = hasPin;
  confirmPin.required = !hasPin;
  get('unlock').textContent = hasPin ? 'Unlock' : 'Set PIN';
  showError('login-error');
  show('login');
}

function renderLiveControls(link) {
  const active = Boolean(link);
  const qr = active ? Designs.liveQr() : '';
  if (qr) get('live-qr').src = qr;
  else get('live-qr').removeAttribute('src');
  get('live-qr').hidden = !qr;
  get('live-link').value = link;
  get('live-link').hidden = !active;
  get('copy-live').hidden = !active;
  get('stop-live').hidden = !active;
  get('start-live').hidden = active;
  get('live-status').hidden = !active;
  get('live-status').textContent = active ? 'Sharing is on.' : '';
  showError('live-error');
}

get('start-live').addEventListener('click', () => {
  const result = Designs.startLive();
  if (result.startsWith('http://')) renderLiveControls(result);
  else showError('live-error', result || 'Could not start sharing.');
});
get('copy-live').addEventListener('click', () => {
  if (Designs.copyLiveLink()) get('live-status').textContent = 'Private link copied.';
});
get('stop-live').addEventListener('click', () => {
  Designs.stopLive();
  renderLiveControls('');
});

function renderAdmin() {
  renderLiveControls(Designs.liveLink());
  const designs = readDesigns();
  showError('admin-error', designs ? '' : 'Could not load designs.');
  get('admin-empty').hidden = !designs || designs.length > 0;
  get('admin-list').replaceChildren(...(designs || []).map(design => {
    const item = document.createElement('li');
    const image = document.createElement('img');
    image.alt = '';
    image.src = designPhoto(design);
    const description = document.createElement('div');
    const name = document.createElement('strong');
    name.textContent = design.name;
    const type = document.createElement('small');
    type.textContent = design.category;
    description.append(name, type);

    const actions = document.createElement('div');
    actions.className = 'admin-buttons';
    const edit = document.createElement('button');
    edit.type = 'button';
    edit.className = 'pill';
    edit.textContent = 'Edit';
    edit.setAttribute('aria-label', 'Edit ' + design.name);
    edit.addEventListener('click', () => editDesign(design));
    const remove = document.createElement('button');
    remove.type = 'button';
    remove.className = 'pill danger';
    remove.textContent = 'Delete';
    remove.setAttribute('aria-label', 'Delete ' + design.name);
    remove.addEventListener('click', () => {
      if (!window.confirm('Delete “' + design.name + '” from the gallery?')) return;
      if (Designs.delete(design.id)) renderAdmin();
      else showError('admin-error', 'Could not delete the design. Try again.');
    });
    actions.append(edit, remove);
    item.append(image, description, actions);
    return item;
  }));
  show('admin');
}

function editDesign(design) {
  Designs.discardPhoto();
  editingId = design ? design.id : 0;
  get('editor-title').textContent = design ? 'Edit design' : 'Add design';
  get('design-name').value = design ? design.name : '';
  get('design-category').value = design ? design.category : categories[0];
  photoPreview.removeAttribute('src');
  photoPreview.hidden = true;
  photoPicked(design ? designPhoto(design) : '', '');
  show('editor');
}

function photoPicked(url, error) {
  get('pick-photo').disabled = false;
  get('save-design').disabled = false;
  if (url) {
    photoPreview.src = url;
    photoPreview.hidden = false;
  }
  get('pick-photo').textContent = photoPreview.hidden ? 'Choose photo' : 'Replace photo';
  showError('editor-error', error);
}

function adminLocked() {
  if (adminViews.includes(current)) show('home');
}

get('open-admin').addEventListener('click', openAdmin);
get('login-form').addEventListener('submit', event => {
  event.preventDefault();
  if (!get('confirm-label').hidden && pin.value !== confirmPin.value) {
    showError('login-error', 'The PINs do not match.');
    return;
  }
  const message = Designs.unlock(pin.value);
  get('login-form').reset();
  if (message) showError('login-error', message);
  else renderAdmin();
});
get('add-design').addEventListener('click', () => editDesign(null));
get('pick-photo').addEventListener('click', () => {
  if (Designs.pickPhoto()) {
    get('pick-photo').disabled = true;
    get('save-design').disabled = true;
    showError('editor-error');
  } else {
    showError('editor-error', 'Could not open the photo picker. Try again.');
  }
});
get('editor-form').addEventListener('submit', event => {
  event.preventDefault();
  const name = get('design-name').value.trim();
  if (!name) {
    showError('editor-error', 'Enter a design name.');
  } else if (!editingId && photoPreview.hidden) {
    showError('editor-error', 'Choose a photo for this design.');
  } else if (Designs.save(editingId, name, get('design-category').value)) {
    renderAdmin();
  } else {
    showError('editor-error', 'Could not save the design. Try again.');
  }
});
