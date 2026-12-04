const scenes = {
  gameplay: ['Ground Zero · main 1824f00', 'Ground Zero gameplay on the top screen and the touch build palette below'],
  campaign: ['Erekir campaign · main 1824f00', 'The stock Erekir campaign globe and sector controls'],
  research: ['Campaign research · main 1824f00', 'The stock Serpulo research tree on the handheld'],
  logic: ['Processor editor · main 1824f00', 'The processor workspace with stock instruction editing controls'],
  'native-ui': ['Native UI preview · draft PR #908', 'Work-in-progress native UI with Status, World, and Build tabs and a linked bottom-screen map']
};

const screen = document.querySelector('#scene');
const caption = document.querySelector('#scene-caption');
const buttons = [...document.querySelectorAll('[data-scene]')];

for (const button of buttons) {
  button.addEventListener('click', () => {
    const key = button.dataset.scene;
    const [label, description] = scenes[key];
    screen.src = `art/${key}.png`;
    screen.alt = description;
    caption.textContent = label;
    for (const choice of buttons) choice.setAttribute('aria-pressed', String(choice === button));
  });
}

const statusSource = document.querySelector('#status-source');
async function loadProgress() {
  try {
    const response = await fetch('data.json', {cache: 'no-store'});
    if (!response.ok) throw new Error('Progress snapshot unavailable');
    const {port_progress: software, hardware_progress: hardware, sha} = await response.json();
    if (Number.isFinite(software?.percent)) {
      document.querySelector('#software-progress').textContent = `${software.percent.toFixed(1)}%`;
    }
    if (Number.isInteger(hardware?.verified) && Number.isInteger(hardware?.total)) {
      document.querySelector('#hardware-progress').textContent = `${hardware.verified} / ${hardware.total}`;
    }
    statusSource.textContent = software && hardware ? 'Published verification snapshot.' : 'Verification data is incomplete.';
    if (typeof sha === 'string' && /^[a-f0-9]{40}$/i.test(sha)) {
      const commit = document.createElement('a');
      commit.href = `https://github.com/levkeveli/Min3DStry/commit/${sha}`;
      commit.textContent = sha.slice(0, 7);
      statusSource.append(' ', commit);
    }
  } catch {
    statusSource.textContent = 'Verification data is currently unavailable.';
  }
}
loadProgress();

const battle = document.querySelector('#hero-battle');
const battleToggle = document.querySelector('#battle-toggle');
const reducedMotion = window.matchMedia('(prefers-reduced-motion: reduce)');

async function playBattle() {
  if (!battle.src) battle.src = battle.dataset.src;
  try {
    await battle.play();
  } catch {
    battleToggle.textContent = 'Play battle';
  }
}

battleToggle.hidden = false;
battleToggle.addEventListener('click', () => {
  if (battle.paused) void playBattle();
  else battle.pause();
});
battle.addEventListener('play', () => { battleToggle.textContent = 'Pause battle'; });
battle.addEventListener('pause', () => { battleToggle.textContent = 'Play battle'; });
reducedMotion.addEventListener('change', event => {
  if (event.matches) battle.pause();
});
if (!reducedMotion.matches && !navigator.connection?.saveData) void playBattle();
