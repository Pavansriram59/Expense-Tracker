import { faArrowRightArrowLeft, faBars, faCalendarDays, faChartColumn, faCircleCheck,
  faGear, faLayerGroup, faLeaf, faListCheck, faMoon, faPiggyBank, faSun, faTableCellsLarge,
  faTags, faUsers, faWallet, faXmark } from '@fortawesome/free-solid-svg-icons';

/** Free SVG definitions used by the finance shell and feedback components. */
export const icons = {
  dashboard: faTableCellsLarge, accounts: faWallet, transactions: faArrowRightArrowLeft,
  categories: faTags, budgets: faLayerGroup, splits: faUsers, settings: faGear,
  review: faListCheck, analytics: faChartColumn, goals: faPiggyBank, recurring: faCalendarDays,
  brand: faLeaf, menu: faBars, close: faXmark, sun: faSun, moon: faMoon, success: faCircleCheck,
};