import { faArrowDown, faArrowRightArrowLeft, faArrowUp, faBars, faCalendarDays, faChartColumn, faCheck, faChevronDown, faCircleCheck,
  faCreditCard, faEnvelope, faGear, faLayerGroup, faLeaf, faListCheck, faLock, faMessage, faMoon,
  faPen, faPiggyBank, faPlus, faRotate, faSun, faTableCellsLarge, faTags, faTriangleExclamation, faUsers, faWallet, faXmark } from '@fortawesome/free-solid-svg-icons';

/** Free SVG definitions used by the finance shell and feedback components. */
export const icons = {
  dashboard: faTableCellsLarge, accounts: faWallet, transactions: faArrowRightArrowLeft,
  categories: faTags, budgets: faLayerGroup, splits: faUsers, settings: faGear,
  review: faListCheck, analytics: faChartColumn, goals: faPiggyBank, recurring: faCalendarDays,
  brand: faLeaf, menu: faBars, close: faXmark, sun: faSun, moon: faMoon, success: faCircleCheck,
  income: faArrowDown, expense: faArrowUp, card: faCreditCard, gmail: faEnvelope, sms: faMessage,
  manual: faPen, add: faPlus, sync: faRotate, privacy: faLock, warning: faTriangleExclamation, check: faCheck, chevron: faChevronDown,
};
