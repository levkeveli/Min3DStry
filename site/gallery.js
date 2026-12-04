const scenes = {
  glacier: ['Glacier · New 3DS Azahar', 'Glacier gameplay on the top screen and the touch build palette below'],
  gameplay: ['Ground Zero · New 3DS Azahar', 'Ground Zero gameplay with the stock top-screen status HUD'],
  research: ['Campaign research · New 3DS Azahar', 'The stock Mindustry research tree on the handheld'],
  logic: ['Processor editor · New 3DS Azahar', 'The stock processor variable description and editor']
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
